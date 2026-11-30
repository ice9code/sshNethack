package com.sshnethack

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.sshnethack.nethack.AppDisplayMode
import com.sshnethack.nethack.FullScreenTab
import com.sshnethack.nethack.NetHackViewModel
import com.sshnethack.ssh.ConnectionState
import com.sshnethack.ui.AccentGreen
import com.sshnethack.ui.SshNethackTheme
import com.sshnethack.ui.BottomStatusBar
import com.sshnethack.ui.ConnectScreen
import com.sshnethack.ui.FullScreenReaderOverlay
import com.sshnethack.ui.LineInputBar
import com.sshnethack.ui.MoreCommandsOverlay
import com.sshnethack.ui.PinnedHudBar
import com.sshnethack.ui.QuickActionBar
import com.sshnethack.ui.RawKeyboardCaptureView
import com.sshnethack.ui.TerminalBg
import com.sshnethack.ui.TerminalCanvas
import com.sshnethack.ui.TerminalModeBar
import com.sshnethack.ui.TextPrimary
import com.sshnethack.ui.TextSecondary

class MainActivity : ComponentActivity() {

    private val viewModel: NetHackViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Foreground service runs regardless; notification visibility is optional */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()

        setContent {
            SshNethackTheme {
                SshNethackApp(viewModel = viewModel)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

@Composable
private fun SshNethackApp(viewModel: NetHackViewModel) {
    val connectionState by viewModel.connectionState.collectAsState()
    val hostKeyPrompt by viewModel.hostKeyPrompt.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    if (connectionState !is ConnectionState.Connected) {
        ConnectScreen(
            profiles = uiState.profiles,
            selectedProfileId = uiState.selectedProfileId,
            connectionState = connectionState,
            hostKeyPrompt = hostKeyPrompt,
            preferences = uiState.preferences,
            onSelectProfile = viewModel::selectProfile,
            onConnect = viewModel::connect,
            onCancelConnect = viewModel::disconnect,
            onSaveProfile = viewModel::saveProfile,
            onDeleteProfile = viewModel::deleteProfile,
            onRespondHostKey = viewModel::respondHostKey,
            onUpdatePreferences = viewModel::updatePreferences
        )
        return
    }

    val connectedConfig = (connectionState as ConnectionState.Connected).config
    var zoomScale by remember { mutableFloatStateOf(1.0f) }
    var keyboardRequestToken by remember { mutableIntStateOf(0) }
    var hideKeyboardToken by remember { mutableIntStateOf(0) }
    var showMoreCommands by remember { mutableStateOf(false) }
    val isGameMode = uiState.displayMode == AppDisplayMode.GAME
    val isDungeonGameplay = isGameMode && uiState.isInDungeon

    // Stay in Game Mode from login through dungeon gameplay:
    // - During login / Terminal Mode: show standard soft keyboard at 1.0x fit-screen
    // - Once dungeon gameplay begins in Game Mode: hide keyboard and auto-zoom to 2.4x centered on '@'
    LaunchedEffect(isDungeonGameplay) {
        if (isDungeonGameplay) {
            hideKeyboardToken++
            if (zoomScale < 1.5f) {
                zoomScale = 2.4f
            }
        } else {
            showMoreCommands = false
            zoomScale = 1.0f
            keyboardRequestToken++
        }
    }

    Surface(
        color = TerminalBg,
        modifier = Modifier.fillMaxSize()
    ) {
        // Keep hidden direct InputConnection view mounted so toggling LineInputBar never resets its show/hide tokens
        RawKeyboardCaptureView(
            keyboardRequestToken = keyboardRequestToken,
            hideKeyboardToken = hideKeyboardToken,
            onChar = viewModel::sendChar,
            onCtrlChar = viewModel::sendCtrlChar,
            onBackspace = viewModel::sendBackspace,
            onEnter = viewModel::sendEnter,
            onEscape = viewModel::sendEscape,
            onTab = viewModel::sendTab,
            onArrow = viewModel::sendArrowKey
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
        ) {
            PinnedHudBar(
                displayMode = uiState.displayMode,
                isInDungeon = uiState.isInDungeon,
                serverLabel = connectedConfig.displayTarget,
                parsed = uiState.parsed,
                zoomScale = zoomScale,
                autoFollowCursor = uiState.preferences.autoFollowCursor,
                onSelectMode = viewModel::setDisplayMode,
                onOpenTab = viewModel::setFullScreenTab,
                onAdvanceMore = { viewModel.sendChar(' ') },
                onToggleAutoFollow = {
                    viewModel.updatePreferences { it.copy(autoFollowCursor = !it.autoFollowCursor) }
                },
                onToggleZoomPreset = {
                    zoomScale = if (zoomScale < 1.5f) 2.4f else 1.0f
                },
                onDisconnect = viewModel::disconnect
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                TerminalCanvas(
                    snapshot = uiState.snapshot,
                    playerRow = uiState.parsed.playerRow,
                    playerCol = uiState.parsed.playerCol,
                    zoomScale = zoomScale,
                    autoFollowCursor = isDungeonGameplay && uiState.preferences.autoFollowCursor,
                    tapToMove = isDungeonGameplay && uiState.preferences.tapToMove,
                    hasMorePrompt = isDungeonGameplay && uiState.parsed.hasMorePrompt,
                    isInGame = isDungeonGameplay,
                    cropHudRows = isDungeonGameplay && uiState.parsed.status.hasVitals,
                    onZoomChange = { zoomScale = it },
                    onMoveDirection = { dir -> viewModel.sendDirection(dir, forceRun = false) },
                    onRunDirection = { dir -> viewModel.sendDirection(dir, forceRun = true) },
                    onAdvanceMore = { viewModel.sendChar(' ') },
                    onTapInLobby = { keyboardRequestToken++ },
                    modifier = Modifier.fillMaxSize()
                )

                if (isDungeonGameplay && uiState.isInitializingDungeon) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(TerminalBg)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(
                                color = AccentGreen,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "초기화 중...",
                                color = TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "서버 옵션 확인 중",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            // Character Status Panel is shown ONLY in Game Mode during dungeon play
            if (isDungeonGameplay) {
                BottomStatusBar(status = uiState.parsed.status)
            }

            if (uiState.showLineInputBar) {
                LineInputBar(
                    onSendLine = { line, appendEnter ->
                        viewModel.sendRawString(if (appendEnter) "$line\r" else line)
                    },
                    onClose = viewModel::toggleLineInputBar
                )
            }

            if (isDungeonGameplay) {
                QuickActionBar(
                    parsed = uiState.parsed,
                    movementMode = uiState.preferences.movementMode,
                    onDirection = { dir -> viewModel.sendDirection(dir, forceRun = false) },
                    onOpenInventory = viewModel::openFullScreenInventory,
                    onOpenMoreCommands = { showMoreCommands = true },
                    onShowSoftKeyboard = {
                        if (uiState.showLineInputBar) {
                            viewModel.toggleLineInputBar()
                        }
                        keyboardRequestToken++
                    },
                    onSendChar = viewModel::sendChar,
                    onSendCtrl = viewModel::sendCtrlChar,
                    onSendMeta = viewModel::sendMetaChar,
                    onSendRaw = viewModel::sendRawString
                )
            } else {
                TerminalModeBar(
                    ctrlArmed = uiState.ctrlArmed,
                    onToggleCtrl = viewModel::toggleCtrl,
                    onEscape = viewModel::sendEscape,
                    onTab = viewModel::sendTab,
                    onShowSoftKeyboard = {
                        if (uiState.showLineInputBar) {
                            viewModel.toggleLineInputBar()
                        }
                        keyboardRequestToken++
                    },
                    onToggleLineInput = viewModel::toggleLineInputBar
                )
            }
        }

        // Full-Screen Message / Inventory & More Commands Overlays (Game Mode dungeon play ONLY)
        if (isDungeonGameplay) {
            FullScreenReaderOverlay(
                activeTab = uiState.fullScreenTab,
                parsed = uiState.parsed,
                onSwitchTab = viewModel::setFullScreenTab,
                onDismiss = { viewModel.setFullScreenTab(FullScreenTab.NONE) },
                onSendChar = viewModel::sendChar,
                onSendCtrl = viewModel::sendCtrlChar,
                onSendRaw = viewModel::sendRawString,
                onSelectMenuItem = viewModel::selectMenuItem,
                onEscape = viewModel::sendEscape,
                onEnter = viewModel::sendEnter
            )

            MoreCommandsOverlay(
                visible = showMoreCommands,
                onDismiss = { showMoreCommands = false },
                onSendChar = viewModel::sendChar,
                onSendCtrl = viewModel::sendCtrlChar,
                onSendMeta = viewModel::sendMetaChar,
                onSendRaw = viewModel::sendRawString,
                onShowSoftKeyboard = {
                    if (uiState.showLineInputBar) {
                        viewModel.toggleLineInputBar()
                    }
                    keyboardRequestToken++
                },
                onToggleLineInput = viewModel::toggleLineInputBar
            )
        }
    }
}
