package com.sshnethack.ssh

import com.jcraft.jsch.ChannelShell
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.UIKeyboardInteractive
import com.jcraft.jsch.UserInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.OutputStream
import java.util.Properties
import java.util.concurrent.atomic.AtomicLong

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val target: String) : ConnectionState
    data class Connected(val config: SshConfig) : ConnectionState
    data class Error(val message: String) : ConnectionState
}

/**
 * Manages the SSH2 connection, PTY allocation, TOFU host key verification, keep-alives,
 * and serialized input/output streams for `nethack@alt.org` and custom SSH servers.
 */
class SshSessionManager(
    knownHostsFile: File
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val hostKeyStore = TofuHostKeyStore(knownHostsFile)

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _hostKeyPrompt = MutableStateFlow<HostKeyPrompt?>(null)
    val hostKeyPrompt: StateFlow<HostKeyPrompt?> = _hostKeyPrompt.asStateFlow()

    @Volatile
    private var pendingHostKeyDecision: CompletableDeferred<Boolean>? = null

    @Volatile
    private var pendingHostKeyEntry: Pair<String, String>? = null

    private val connectionGen = AtomicLong(0L)

    private val _incomingBytes = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    val incomingBytes: SharedFlow<ByteArray> = _incomingBytes.asSharedFlow()

    private var sessionJob: Job? = null
    private var writeJob: Job? = null
    private var outgoingChannel: Channel<ByteArray>? = null

    @Volatile
    private var activeSession: Session? = null

    @Volatile
    private var activeShell: ChannelShell? = null

    fun connect(config: SshConfig, onConnected: () -> Unit = {}, onDisconnected: () -> Unit = {}) {
        disconnect()
        val myGen = connectionGen.incrementAndGet()
        _connectionState.value = ConnectionState.Connecting(config.displayTarget)

        val outChan = Channel<ByteArray>(capacity = 512)
        outgoingChannel = outChan

        sessionJob = scope.launch {
            var session: Session? = null
            var channel: ChannelShell? = null
            var localWriteJob: Job? = null
            try {
                val jsch = JSch()
                jsch.hostKeyRepository = createTofuRepository(config)

                if (config.privateKeyPem.isNotBlank()) {
                    val keyBytes = config.privateKeyPem.trim().toByteArray(Charsets.UTF_8)
                    val passphraseBytes = if (config.password.isNotEmpty()) {
                        config.password.toByteArray(Charsets.UTF_8)
                    } else {
                        null
                    }
                    jsch.addIdentity("user_key", keyBytes, null, passphraseBytes)
                }

                session = jsch.getSession(config.username.trim(), config.host.trim(), config.port)
                if (connectionGen.get() != myGen) return@launch
                activeSession = session

                if (config.password.isNotEmpty() && config.privateKeyPem.isBlank()) {
                    session.setPassword(config.password)
                }

                val props = Properties().apply {
                    put("StrictHostKeyChecking", "ask")
                    put(
                        "PreferredAuthentications",
                        if (config.privateKeyPem.isNotBlank()) {
                            "publickey,keyboard-interactive,password"
                        } else {
                            // Note: JSch tries "none" first automatically (used by nethack@alt.org),
                            // then falls back to keyboard-interactive / password.
                            "keyboard-interactive,password,publickey"
                        }
                    )
                }
                session.setConfig(props)
                session.userInfo = createUserInfo(config)
                session.timeout = 20_000
                session.setServerAliveInterval(15_000)
                session.serverAliveCountMax = 4

                session.connect(20_000)
                if (connectionGen.get() != myGen) return@launch

                channel = session.openChannel("shell") as ChannelShell
                activeShell = channel
                channel.setPty(true)
                channel.setPtyType(config.termType)
                channel.setPtySize(config.cols, config.rows, config.cols * 8, config.rows * 16)

                val inputStream = channel.inputStream
                val outputStream: OutputStream = channel.outputStream
                channel.connect(15_000)
                if (connectionGen.get() != myGen) return@launch

                _connectionState.value = ConnectionState.Connected(config)
                onConnected()

                localWriteJob = launch {
                    try {
                        for (packet in outChan) {
                            outputStream.write(packet)
                            outputStream.flush()
                        }
                    } catch (_: Exception) {
                        // Stream closed on disconnect
                    }
                }
                writeJob = localWriteJob

                val readBuf = ByteArray(8192)
                while (isActive && !channel.isClosed && session.isConnected && connectionGen.get() == myGen) {
                    val readCount = inputStream.read(readBuf)
                    if (readCount < 0) break
                    if (readCount > 0) {
                        _incomingBytes.emit(readBuf.copyOfRange(0, readCount))
                    }
                }

                if (connectionGen.get() == myGen && _connectionState.value is ConnectionState.Connected) {
                    _connectionState.value = ConnectionState.Disconnected
                }
            } catch (e: Exception) {
                val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
                if (connectionGen.get() == myGen && _connectionState.value !is ConnectionState.Disconnected) {
                    _connectionState.value = ConnectionState.Error("SSH connection failed: $msg")
                }
            } finally {
                outChan.close()
                localWriteJob?.cancel()
                runCatching { channel?.disconnect() }
                runCatching { session?.disconnect() }
                if (connectionGen.get() == myGen) {
                    _hostKeyPrompt.value = null
                    pendingHostKeyDecision?.cancel()
                    pendingHostKeyDecision = null
                    pendingHostKeyEntry = null
                    activeShell = null
                    activeSession = null
                    onDisconnected()
                }
            }
        }
    }

    fun respondToHostKeyPrompt(accept: Boolean) {
        val entry = pendingHostKeyEntry
        if (accept && entry != null) {
            hostKeyStore.trustKey(entry.first, entry.second)
        }
        _hostKeyPrompt.value = null
        pendingHostKeyEntry = null
        pendingHostKeyDecision?.complete(accept)
    }

    fun sendBytes(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        outgoingChannel?.trySend(bytes)
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        sendBytes(text.toByteArray(Charsets.UTF_8))
    }

    fun resizePty(cols: Int, rows: Int) {
        scope.launch {
            runCatching {
                activeShell?.setPtySize(cols, rows, cols * 8, rows * 16)
            }
        }
    }

    fun disconnect() {
        connectionGen.incrementAndGet()
        _hostKeyPrompt.value = null
        pendingHostKeyDecision?.complete(false)
        pendingHostKeyDecision = null
        pendingHostKeyEntry = null
        outgoingChannel?.close()
        outgoingChannel = null
        writeJob?.cancel()
        writeJob = null
        val ch = activeShell
        val sess = activeSession
        activeShell = null
        activeSession = null
        scope.launch {
            runCatching { ch?.disconnect() }
            runCatching { sess?.disconnect() }
        }
        sessionJob?.cancel()
        sessionJob = null
        _connectionState.value = ConnectionState.Disconnected
    }

    private fun createUserInfo(config: SshConfig): UserInfo {
        return object : UserInfo, UIKeyboardInteractive {
            override fun getPassphrase(): String? = config.password.takeIf { it.isNotEmpty() }
            override fun getPassword(): String? = config.password

            override fun promptPassword(message: String?): Boolean = true
            override fun promptPassphrase(message: String?): Boolean = config.password.isNotEmpty()

            override fun promptYesNo(message: String?): Boolean {
                // Host key prompts are handled explicitly in createTofuRepository()
                return true
            }

            override fun showMessage(message: String?) {
                if (!message.isNullOrBlank()) {
                    val banner = (message.replace("\n", "\r\n") + "\r\n").toByteArray(Charsets.UTF_8)
                    _incomingBytes.tryEmit(banner)
                }
            }

            override fun promptKeyboardInteractive(
                destination: String?,
                name: String?,
                instruction: String?,
                prompt: Array<out String>?,
                echo: BooleanArray?
            ): Array<String>? {
                if (prompt == null || prompt.isEmpty()) return emptyArray()
                // nethack@alt.org uses empty/none auth; for servers requesting password via kbd-interactive:
                return Array(prompt.size) { config.password }
            }
        }
    }

    private fun createTofuRepository(config: SshConfig): HostKeyRepository {
        return object : HostKeyRepository {
            override fun check(host: String, key: ByteArray): Int {
                val keyType = detectKeyType(key)
                return when (val status = hostKeyStore.checkKey(config.host, config.port, keyType, key)) {
                    is TofuHostKeyStore.KeyStatus.Trusted -> HostKeyRepository.OK
                    is TofuHostKeyStore.KeyStatus.Unknown -> {
                        val accepted = awaitUserHostKeyDecision(
                            entryKey = status.entryKey,
                            keyType = keyType,
                            fingerprint = status.fingerprint,
                            isMismatch = false
                        )
                        if (accepted) HostKeyRepository.OK else HostKeyRepository.CHANGED
                    }
                    is TofuHostKeyStore.KeyStatus.Mismatch -> {
                        val accepted = awaitUserHostKeyDecision(
                            entryKey = status.entryKey,
                            keyType = keyType,
                            fingerprint = status.fingerprint,
                            isMismatch = true
                        )
                        if (accepted) HostKeyRepository.OK else HostKeyRepository.CHANGED
                    }
                }
            }

            override fun add(hostkey: HostKey?, ui: UserInfo?) {
                // Persisted via respondToHostKeyPrompt when user approves
            }

            override fun remove(host: String?, type: String?) {}
            override fun remove(host: String?, type: String?, key: ByteArray?) {}
            override fun getKnownHostsRepositoryID(): String = "sshnethack_tofu_store"
            override fun getHostKey(): Array<HostKey> = emptyArray()
            override fun getHostKey(host: String?, type: String?): Array<HostKey> = emptyArray()
        }
    }

    private fun awaitUserHostKeyDecision(
        entryKey: String,
        keyType: String,
        fingerprint: String,
        isMismatch: Boolean
    ): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        pendingHostKeyDecision = deferred
        pendingHostKeyEntry = entryKey to fingerprint
        _hostKeyPrompt.value = HostKeyPrompt(
            hostPortKey = entryKey.substringBefore('|'),
            keyType = keyType,
            sha256Fingerprint = fingerprint,
            isMismatch = isMismatch
        )
        return runBlocking {
            deferred.await()
        }
    }

    private fun detectKeyType(keyBytes: ByteArray): String {
        if (keyBytes.size < 8) return "ssh-key"
        val len = ((keyBytes[0].toInt() and 0xFF) shl 24) or
            ((keyBytes[1].toInt() and 0xFF) shl 16) or
            ((keyBytes[2].toInt() and 0xFF) shl 8) or
            (keyBytes[3].toInt() and 0xFF)
        return if (len in 1..64 && 4 + len <= keyBytes.size) {
            String(keyBytes, 4, len, Charsets.US_ASCII)
        } else {
            "ssh-key"
        }
    }
}

/**
 * Process-wide singleton holder so `NetHackViewModel` and `SshForegroundService` share one session.
 */
object SshSessionHolder {
    @Volatile
    private var instance: SshSessionManager? = null

    fun get(filesDir: File): SshSessionManager {
        return instance ?: synchronized(this) {
            instance ?: SshSessionManager(File(filesDir, "known_hosts.json")).also { instance = it }
        }
    }
}
