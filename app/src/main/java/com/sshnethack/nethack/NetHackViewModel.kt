package com.sshnethack.nethack

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sshnethack.ssh.ConnectionState
import com.sshnethack.ssh.HostKeyPrompt
import com.sshnethack.ssh.MovementMode
import com.sshnethack.ssh.ProfileRepository
import com.sshnethack.ssh.SshConfig
import com.sshnethack.ssh.SshForegroundService
import com.sshnethack.ssh.SshSessionHolder
import com.sshnethack.ssh.UserPreferences
import com.sshnethack.terminal.AnsiTerminalEmulator
import com.sshnethack.terminal.TerminalSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class FullScreenTab {
    NONE,
    MESSAGES,
    INVENTORY,
    RAW_SCREEN
}

enum class AppDisplayMode {
    GAME,
    TERMINAL
}

enum class Direction8 {
    NW, N, NE,
    W, WAIT, E,
    SW, S, SE
}

data class TerminalUiState(
    val snapshot: TerminalSnapshot = TerminalSnapshot.empty(80, 24),
    val parsed: NetHackParsedState = NetHackParsedState(),
    val displayMode: AppDisplayMode = AppDisplayMode.GAME,
    val isInDungeon: Boolean = false,
    val isInitializingDungeon: Boolean = false,
    val ctrlArmed: Boolean = false,
    val metaArmed: Boolean = false,
    val runPrefixArmed: Boolean = false,
    val fullScreenTab: FullScreenTab = FullScreenTab.NONE,
    val showLineInputBar: Boolean = false,
    val preferences: UserPreferences = UserPreferences(),
    val profiles: List<SshConfig> = listOf(SshConfig.NAO_DEFAULT),
    val selectedProfileId: String = SshConfig.NAO_DEFAULT.id
)

class NetHackViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val profileRepo = ProfileRepository(appContext)
    private val sshManager = SshSessionHolder.get(appContext.filesDir)
    private val parser = NetHackScreenParser()

    private val emulator = AnsiTerminalEmulator(
        cols = 80,
        rows = 24,
        onWriteBack = { reply -> sshManager.sendBytes(reply) }
    )

    val connectionState: StateFlow<ConnectionState> = sshManager.connectionState
    val hostKeyPrompt: StateFlow<HostKeyPrompt?> = sshManager.hostKeyPrompt

    private val _uiState = MutableStateFlow(
        TerminalUiState(
            preferences = profileRepo.loadPreferences(),
            profiles = profileRepo.loadProfiles()
        )
    )
    val uiState: StateFlow<TerminalUiState> = _uiState.asStateFlow()

    private val dirtyFlag = AtomicBoolean(false)
    private var lastAutoOpenedMenuSignature: String? = null
    private var lastAutoExpandedPromptText: String? = null
    private var awaitingAutoExpandedMenu = false
    private var autoDismissPromptMenu = false

    private data class PendingMove(
        val dir: Direction8,
        val isRun: Boolean,
        val modeUsed: MovementMode,
        val sentAtMs: Long,
        val baselineVersion: Long,
        val baselineRow: Int,
        val baselineCol: Int
    )

    @Volatile
    private var pendingMove: PendingMove? = null

    // Startup `O` (Options) probe state to deterministically detect `number_pad`
    private var hasCompletedOptionsProbe = false
    private var hasConfirmedOptionsMode = false
    private var isProbingOptions = false
    private var isClosingOptionsProbe = false
    private var optionsProbePagesSent = 0
    private var lastProbedPageHash = 0
    private var optionsProbeStartJob: kotlinx.coroutines.Job? = null
    private var optionsProbeTimeoutJob: kotlinx.coroutines.Job? = null
    private var optionsProbeCloseJob: kotlinx.coroutines.Job? = null

    init {
        // Coalesce incoming SSH byte chunks into ~60fps frame snapshots
        viewModelScope.launch {
            sshManager.incomingBytes.collect { chunk ->
                emulator.processBytes(chunk)
                if (dirtyFlag.compareAndSet(false, true)) {
                    launch {
                        delay(16L)
                        dirtyFlag.set(false)
                        publishSnapshot()
                    }
                }
            }
        }
    }

    private fun publishSnapshot() {
        val snap = emulator.snapshot()
        val parsed = parser.parse(snap)

        // 0. If we just sent Esc to close the `O` menu, wait until the dungeon map is cleanly redrawn
        if (isClosingOptionsProbe && parsed.status.hasVitals && parsed.activeMenu == null) {
            isClosingOptionsProbe = false
            optionsProbeCloseJob?.cancel()
            optionsProbeCloseJob = null
        }

        // 1. Passively sync `number_pad` whenever NetHack's Options (`O`) menu displays it
        parsed.detectedNumberPadMode?.let { detected ->
            hasConfirmedOptionsMode = true
            if (_uiState.value.preferences.movementMode != detected) {
                updatePreferences { it.copy(movementMode = detected) }
            }
            if (isProbingOptions) {
                finishOptionsProbe(sendEscape = true)
            }
        }

        // 2. Drive the automatic 0-turn `O` Options probe once when entering gameplay
        driveStartupOptionsProbe(parsed)

        // 3. Fallback auto-recovery ONLY if `O` has not already confirmed the exact server mode
        if (!isProbingOptions && !isClosingOptionsProbe && !hasConfirmedOptionsMode) {
            checkAndAutoRecoverMovementMode(snap, parsed)
        }

        val readyToStartProbe = !hasCompletedOptionsProbe &&
            parsed.status.hasVitals &&
            !parsed.hasMorePrompt &&
            parsed.activeMenu == null &&
            parsed.promptChoices.isEmpty()
        val initializingDungeon = isProbingOptions || isClosingOptionsProbe || readyToStartProbe

        _uiState.update { prev ->
            // Once dungeon vitals appear, stay in dungeon state even during full-screen menus (`O`, `i`, `Ctrl+X`);
            // only leave dungeon state if we return to dgamelaunch lobby.
            val screenTextLower = parsed.rawScreenLines.take(8).joinToString(" ").lowercase()
            val looksLikeLobby = screenTextLower.contains("dgamelaunch") ||
                screenTextLower.contains("logged in as:") ||
                (screenTextLower.contains("l) login") && screenTextLower.contains("r) register"))

            val nextInDungeon = when {
                parsed.status.hasVitals -> true
                looksLikeLobby -> false
                else -> prev.isInDungeon
            }

            // While silently probing `O` for `number_pad` (or waiting for Esc to redraw dungeon),
            // keep dungeon hidden behind "초기화 중..." so the user never sees options pages flashing!
            if (isProbingOptions || isClosingOptionsProbe) {
                return@update prev.copy(
                    isInDungeon = nextInDungeon,
                    isInitializingDungeon = nextInDungeon
                )
            }

            var nextTab = if (prev.displayMode == AppDisplayMode.TERMINAL) {
                FullScreenTab.NONE
            } else {
                prev.fullScreenTab
            }

            val menuSig = parsed.activeMenu?.let { m ->
                "${m.title}|${m.items.size}|${m.footerPrompt}"
            }

            // Auto-expand item selection prompts (`[... ?*]`, e.g. `w`, `e`, `q`, `r`, `d`) by sending `?`
            // and opening the full-screen menu as soon as the server sends the item list.
            if (prev.displayMode == AppDisplayMode.GAME && nextInDungeon) {
                val hasQuestionChoice = '?' in parsed.promptChoices && !parsed.hasMorePrompt
                if (hasQuestionChoice && menuSig == null) {
                    if (parsed.topMessage != lastAutoExpandedPromptText) {
                        lastAutoExpandedPromptText = parsed.topMessage
                        awaitingAutoExpandedMenu = true
                        sshManager.sendText("?")
                    }
                } else if (!hasQuestionChoice && menuSig == null) {
                    lastAutoExpandedPromptText = null
                    awaitingAutoExpandedMenu = false
                }

                if (awaitingAutoExpandedMenu && menuSig != null) {
                    awaitingAutoExpandedMenu = false
                    autoDismissPromptMenu = true
                    lastAutoOpenedMenuSignature = menuSig
                    nextTab = FullScreenTab.INVENTORY
                } else if (autoDismissPromptMenu && menuSig == null && nextTab == FullScreenTab.INVENTORY) {
                    autoDismissPromptMenu = false
                    lastAutoOpenedMenuSignature = null
                    nextTab = FullScreenTab.NONE
                }
            }

            if (prev.displayMode == AppDisplayMode.GAME && nextInDungeon && prev.preferences.autoPopupMenus) {
                if (menuSig != null && menuSig != lastAutoOpenedMenuSignature && nextTab == FullScreenTab.NONE) {
                    lastAutoOpenedMenuSignature = menuSig
                    nextTab = FullScreenTab.INVENTORY
                } else if (menuSig == null && nextTab == FullScreenTab.INVENTORY) {
                    lastAutoOpenedMenuSignature = null
                    nextTab = FullScreenTab.NONE
                }
            }
            if (menuSig == null) {
                lastAutoOpenedMenuSignature = null
            }
            prev.copy(
                snapshot = snap,
                parsed = parsed,
                isInDungeon = nextInDungeon,
                isInitializingDungeon = nextInDungeon && initializingDungeon,
                fullScreenTab = nextTab
            )
        }
    }

    private fun driveStartupOptionsProbe(parsed: NetHackParsedState) {
        // Schedule startup `O` probe once gameplay settles with no --More-- / menu / prompt blocking
        if (!hasCompletedOptionsProbe && !isProbingOptions) {
            if (!parsed.status.hasVitals) return
            val ready = !parsed.hasMorePrompt && parsed.activeMenu == null && parsed.promptChoices.isEmpty()
            if (!ready) {
                optionsProbeStartJob?.cancel()
                optionsProbeStartJob = null
                return
            }
            if (optionsProbeStartJob == null) {
                optionsProbeStartJob = viewModelScope.launch {
                    delay(200L)
                    val latest = _uiState.value.parsed
                    if (!hasCompletedOptionsProbe &&
                        !isProbingOptions &&
                        latest.status.hasVitals &&
                        !latest.hasMorePrompt &&
                        latest.activeMenu == null &&
                        latest.promptChoices.isEmpty()
                    ) {
                        isProbingOptions = true
                        optionsProbePagesSent = 0
                        lastProbedPageHash = latest.rawScreenLines.joinToString("\n").hashCode()
                        sshManager.sendText("O")
                        optionsProbeTimeoutJob?.cancel()
                        optionsProbeTimeoutJob = viewModelScope.launch {
                            delay(4000L)
                            if (isProbingOptions) {
                                finishOptionsProbe(sendEscape = true)
                            }
                        }
                    }
                    optionsProbeStartJob = null
                }
            }
            return
        }

        if (!isProbingOptions) return

        // Advance only when a genuinely new options page arrives (never drop fast <140ms server replies!)
        val screenText = parsed.rawScreenLines.joinToString("\n")
        val pageHash = screenText.hashCode()
        if (pageHash == lastProbedPageHash) return
        lastProbedPageHash = pageHash

        val reachedEnd = screenText.contains("(end)")
        val hasNextPage = parsed.hasMorePrompt ||
            parsed.activeMenu?.isMultiPage == true ||
            Regex("""\(\d+\s+of\s+\d+\)""").containsMatchIn(screenText)

        if (hasNextPage && !reachedEnd && optionsProbePagesSent < 10) {
            optionsProbePagesSent++
            sshManager.sendText(" ")
        } else if (reachedEnd || optionsProbePagesSent >= 10) {
            finishOptionsProbe(sendEscape = true)
        }
    }

    private fun finishOptionsProbe(sendEscape: Boolean) {
        isProbingOptions = false
        hasCompletedOptionsProbe = true
        optionsProbeStartJob?.cancel()
        optionsProbeStartJob = null
        optionsProbeTimeoutJob?.cancel()
        optionsProbeTimeoutJob = null
        optionsProbeCloseJob?.cancel()
        optionsProbeCloseJob = null
        if (sendEscape) {
            isClosingOptionsProbe = true
            sshManager.sendBytes(byteArrayOf(0x1B))
            // Safety fallback in case server doesn't redraw vitals within 600ms
            optionsProbeCloseJob = viewModelScope.launch {
                delay(600L)
                if (isClosingOptionsProbe) {
                    isClosingOptionsProbe = false
                    val snap = emulator.snapshot()
                    val parsed = parser.parse(snap)
                    _uiState.update {
                        it.copy(
                            snapshot = snap,
                            parsed = parsed,
                            isInitializingDungeon = false
                        )
                    }
                }
                optionsProbeCloseJob = null
            }
        } else {
            isClosingOptionsProbe = false
            val snap = emulator.snapshot()
            val parsed = parser.parse(snap)
            _uiState.update {
                it.copy(
                    snapshot = snap,
                    parsed = parsed,
                    isInitializingDungeon = false
                )
            }
        }
    }

    private fun checkAndAutoRecoverMovementMode(snap: TerminalSnapshot, parsed: NetHackParsedState) {
        val move = pendingMove ?: return
        val ageMs = System.currentTimeMillis() - move.sentAtMs
        if (ageMs > 1500L) {
            pendingMove = null
            return
        }

        // If player '@' actually moved on the dungeon map, our current mode is confirmed valid.
        // Use stable parsed.playerRow/Col rather than snap.cursorRow/Col because error/prompt
        // messages move the terminal cursor to Row 0 even though '@' did not move.
        val curPlayerRow = parsed.playerRow
        val curPlayerCol = parsed.playerCol
        if (curPlayerRow != null && curPlayerCol != null &&
            (curPlayerRow != move.baselineRow || curPlayerCol != move.baselineCol)
        ) {
            pendingMove = null
            return
        }

        val msg = parsed.topMessage.lowercase()
        val screenJoined = parsed.rawScreenLines.take(6).joinToString(" ").lowercase()

        if (move.modeUsed == MovementMode.VI_KEYS) {
            val looksLikeNumberPadEnabled = msg.contains("unknown command") || when (move.dir) {
                Direction8.W -> screenJoined.contains("help") || msg.contains("select one item")
                Direction8.S -> msg.contains("jump")
                Direction8.N -> msg.contains("in what direction") || msg.contains("kick")
                Direction8.E -> msg.contains("loot")
                Direction8.NE -> msg.contains("untrap") || msg.contains("in what direction")
                Direction8.NW, Direction8.SW, Direction8.SE, Direction8.WAIT -> false
            }
            if (looksLikeNumberPadEnabled) {
                pendingMove = null
                val needsCancelPrompt = msg.contains("in what direction") ||
                    msg.contains("loot what") ||
                    msg.contains("untrap what") ||
                    msg.contains("jump where") ||
                    screenJoined.contains("help") ||
                    parsed.activeMenu != null
                updatePreferences { it.copy(movementMode = MovementMode.NUMPAD) }
                if (needsCancelPrompt) {
                    sshManager.sendBytes(byteArrayOf(0x1B)) // Esc to cancel unintended prompt/menu
                }
                sendDirectionRaw(move.dir, move.isRun, MovementMode.NUMPAD)
            }
        } else if (move.modeUsed == MovementMode.NUMPAD) {
            if (msg.contains("count:") || screenJoined.contains("count:")) {
                pendingMove = null
                updatePreferences { it.copy(movementMode = MovementMode.VI_KEYS) }
                sshManager.sendBytes(byteArrayOf(0x1B)) // Esc to clear buffered count prefix
                sendDirectionRaw(move.dir, move.isRun, MovementMode.VI_KEYS)
            }
        }
    }

    fun selectProfile(id: String) {
        _uiState.update { it.copy(selectedProfileId = id) }
    }

    fun saveProfile(profile: SshConfig) {
        profileRepo.saveCustomProfile(profile)
        val updated = profileRepo.loadProfiles()
        _uiState.update {
            it.copy(profiles = updated, selectedProfileId = profile.id)
        }
    }

    fun deleteProfile(id: String) {
        profileRepo.deleteCustomProfile(id)
        val updated = profileRepo.loadProfiles()
        _uiState.update {
            it.copy(
                profiles = updated,
                selectedProfileId = updated.firstOrNull()?.id ?: SshConfig.NAO_DEFAULT.id
            )
        }
    }

    fun connect(config: SshConfig) {
        emulator.reset()
        emulator.resize(config.cols, config.rows)
        parser.reset()
        lastAutoOpenedMenuSignature = null
        lastAutoExpandedPromptText = null
        awaitingAutoExpandedMenu = false
        autoDismissPromptMenu = false
        hasCompletedOptionsProbe = false
        hasConfirmedOptionsMode = false
        isProbingOptions = false
        isClosingOptionsProbe = false
        optionsProbePagesSent = 0
        lastProbedPageHash = 0
        optionsProbeStartJob?.cancel()
        optionsProbeStartJob = null
        optionsProbeTimeoutJob?.cancel()
        optionsProbeTimeoutJob = null
        optionsProbeCloseJob?.cancel()
        optionsProbeCloseJob = null
        pendingMove = null
        _uiState.update {
            it.copy(
                snapshot = emulator.snapshot(),
                parsed = NetHackParsedState(),
                displayMode = AppDisplayMode.GAME,
                isInDungeon = false,
                isInitializingDungeon = false,
                ctrlArmed = false,
                metaArmed = false,
                runPrefixArmed = false,
                fullScreenTab = FullScreenTab.NONE
            )
        }
        sshManager.connect(
            config = config,
            onConnected = {
                SshForegroundService.start(appContext, config.displayTarget)
            },
            onDisconnected = {
                SshForegroundService.stop(appContext)
            }
        )
    }

    fun disconnect() {
        optionsProbeStartJob?.cancel()
        optionsProbeStartJob = null
        optionsProbeTimeoutJob?.cancel()
        optionsProbeTimeoutJob = null
        optionsProbeCloseJob?.cancel()
        optionsProbeCloseJob = null
        isProbingOptions = false
        isClosingOptionsProbe = false
        lastAutoExpandedPromptText = null
        awaitingAutoExpandedMenu = false
        autoDismissPromptMenu = false
        pendingMove = null
        sshManager.disconnect()
        SshForegroundService.stop(appContext)
        _uiState.update {
            it.copy(
                isInDungeon = false,
                isInitializingDungeon = false,
                fullScreenTab = FullScreenTab.NONE,
                ctrlArmed = false,
                metaArmed = false,
                runPrefixArmed = false
            )
        }
    }

    fun respondHostKey(accept: Boolean) {
        sshManager.respondToHostKeyPrompt(accept)
    }

    fun toggleCtrl() {
        _uiState.update { it.copy(ctrlArmed = !it.ctrlArmed) }
    }

    fun toggleMeta() {
        _uiState.update { it.copy(metaArmed = !it.metaArmed) }
    }

    fun toggleRunPrefix() {
        _uiState.update { it.copy(runPrefixArmed = !it.runPrefixArmed) }
    }

    fun setDisplayMode(mode: AppDisplayMode) {
        _uiState.update {
            it.copy(
                displayMode = mode,
                fullScreenTab = if (mode == AppDisplayMode.TERMINAL) FullScreenTab.NONE else it.fullScreenTab
            )
        }
    }

    fun toggleDisplayMode() {
        val next = if (_uiState.value.displayMode == AppDisplayMode.GAME) {
            AppDisplayMode.TERMINAL
        } else {
            AppDisplayMode.GAME
        }
        setDisplayMode(next)
    }

    fun setFullScreenTab(tab: FullScreenTab) {
        if (tab == FullScreenTab.NONE) {
            autoDismissPromptMenu = false
        }
        _uiState.update { it.copy(fullScreenTab = tab) }
    }

    fun toggleLineInputBar() {
        _uiState.update { it.copy(showLineInputBar = !it.showLineInputBar) }
    }

    fun updatePreferences(transform: (UserPreferences) -> UserPreferences) {
        _uiState.update { current ->
            val next = transform(current.preferences)
            profileRepo.savePreferences(next)
            current.copy(preferences = next)
        }
    }

    /**
     * Dispatches a single character from keyboard or quick-action button, applying armed Ctrl / Meta modifiers.
     */
    fun sendChar(ch: Char) {
        val state = _uiState.value
        var payload = ByteArray(0)

        if (state.ctrlArmed) {
            val upper = ch.uppercaseChar().code
            val ctrlByte = when (upper) {
                in 'A'.code..'Z'.code -> (upper - 64).toByte()
                '['.code, '3'.code -> 0x1B.toByte()
                '\\'.code, '4'.code -> 0x1C.toByte()
                ']'.code, '5'.code -> 0x1D.toByte()
                '^'.code, '6'.code -> 0x1E.toByte()
                '_'.code, '/'.code, '7'.code -> 0x1F.toByte()
                ' '.code, '2'.code -> 0x00.toByte()
                else -> ch.code.toByte()
            }
            payload = if (state.metaArmed) byteArrayOf(0x1B, ctrlByte) else byteArrayOf(ctrlByte)
        } else if (state.metaArmed) {
            val charBytes = ch.toString().toByteArray(Charsets.UTF_8)
            payload = byteArrayOf(0x1B) + charBytes
        } else {
            payload = ch.toString().toByteArray(Charsets.UTF_8)
        }

        val topMsg = state.parsed.topMessage.trim()
        val isLikelyInputPrompt = topMsg.startsWith("#") ||
            topMsg.endsWith("?") ||
            topMsg.endsWith(":") ||
            topMsg.contains("[")

        if (state.ctrlArmed || state.metaArmed) {
            _uiState.update { it.copy(ctrlArmed = false, metaArmed = false) }
        } else if (ch == 'i' &&
            state.displayMode == AppDisplayMode.GAME &&
            state.isInDungeon &&
            state.parsed.activeMenu == null &&
            state.parsed.promptChoices.isEmpty() &&
            !state.parsed.hasMorePrompt &&
            !isLikelyInputPrompt
        ) {
            _uiState.update { it.copy(fullScreenTab = FullScreenTab.INVENTORY) }
        }
        sshManager.sendBytes(payload)
    }

    fun sendCtrlChar(letter: Char) {
        val upper = letter.uppercaseChar().code
        if (upper in 'A'.code..'Z'.code) {
            sshManager.sendBytes(byteArrayOf((upper - 64).toByte()))
        }
    }

    fun sendMetaChar(letter: Char) {
        sshManager.sendBytes(byteArrayOf(0x1B, letter.code.toByte()))
    }

    fun sendRawString(text: String) {
        if (text.isEmpty()) return
        sshManager.sendText(text)
    }

    fun sendEscape() {
        _uiState.update { it.copy(ctrlArmed = false, metaArmed = false, runPrefixArmed = false) }
        sshManager.sendBytes(byteArrayOf(0x1B))
    }

    fun sendEnter() {
        sshManager.sendBytes(byteArrayOf('\r'.code.toByte()))
    }

    fun sendBackspace() {
        sshManager.sendBytes(byteArrayOf(0x7F))
    }

    fun sendTab() {
        sshManager.sendBytes(byteArrayOf('\t'.code.toByte()))
    }

    fun sendArrowKey(dir: Direction8) {
        val appCursor = _uiState.value.snapshot.applicationCursorKeys
        val prefix = if (appCursor) "\u001bO" else "\u001b["
        val seq = when (dir) {
            Direction8.N -> "${prefix}A"
            Direction8.S -> "${prefix}B"
            Direction8.E -> "${prefix}C"
            Direction8.W -> "${prefix}D"
            else -> return
        }
        sshManager.sendText(seq)
    }

    fun sendDirection(dir: Direction8, forceRun: Boolean = false) {
        val state = _uiState.value
        val mode = state.preferences.movementMode
        val shouldRun = (forceRun || state.runPrefixArmed) && dir != Direction8.WAIT

        if (state.runPrefixArmed && dir != Direction8.WAIT) {
            _uiState.update { it.copy(runPrefixArmed = false) }
        }

        if (dir == Direction8.WAIT) {
            sendChar('.')
            return
        }

        // Record pending move for fallback auto-recovery (only used if `O` hasn't confirmed mode yet)
        if (!hasConfirmedOptionsMode) {
            val snap = state.snapshot
            pendingMove = PendingMove(
                dir = dir,
                isRun = shouldRun,
                modeUsed = mode,
                sentAtMs = System.currentTimeMillis(),
                baselineVersion = snap.version,
                baselineRow = state.parsed.playerRow ?: snap.cursorRow,
                baselineCol = state.parsed.playerCol ?: snap.cursorCol
            )
        }

        sendDirectionRaw(dir, shouldRun, mode)
    }

    fun openFullScreenInventory() {
        sshManager.sendText("i")
        _uiState.update { it.copy(fullScreenTab = FullScreenTab.INVENTORY) }
    }

    private fun sendDirectionRaw(dir: Direction8, run: Boolean, mode: MovementMode) {
        val baseChar = when (mode) {
            MovementMode.VI_KEYS -> when (dir) {
                Direction8.NW -> 'y'
                Direction8.N -> 'k'
                Direction8.NE -> 'u'
                Direction8.W -> 'h'
                Direction8.WAIT -> '.'
                Direction8.E -> 'l'
                Direction8.SW -> 'b'
                Direction8.S -> 'j'
                Direction8.SE -> 'n'
            }
            MovementMode.NUMPAD -> when (dir) {
                Direction8.NW -> '7'
                Direction8.N -> '8'
                Direction8.NE -> '9'
                Direction8.W -> '4'
                Direction8.WAIT -> '.'
                Direction8.E -> '6'
                Direction8.SW -> '1'
                Direction8.S -> '2'
                Direction8.SE -> '3'
            }
        }

        if (run && dir != Direction8.WAIT) {
            if (mode == MovementMode.VI_KEYS) {
                // Uppercase H/J/K/L/Y/U/B/N runs in vi-keys mode
                sshManager.sendText(baseChar.uppercaseChar().toString())
            } else {
                // In number_pad mode, `g` + digit (1..9) runs in that direction (works with number_pad ON)
                sshManager.sendText("g$baseChar")
            }
        } else {
            sshManager.sendText(baseChar.toString())
        }
    }

    fun selectMenuItem(selector: Char, countPrefix: Int? = null) {
        val prefix = if (countPrefix != null && countPrefix > 1) countPrefix.toString() else ""
        sshManager.sendText("$prefix$selector")
    }
}
