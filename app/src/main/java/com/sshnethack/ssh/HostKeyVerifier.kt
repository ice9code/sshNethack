package com.sshnethack.ssh

import java.io.File
import java.security.MessageDigest
import java.util.Base64

data class HostKeyPrompt(
    val hostPortKey: String,
    val keyType: String,
    val sha256Fingerprint: String,
    val isMismatch: Boolean
)

/**
 * Trust-On-First-Use (TOFU) host key store persisted in app-private storage.
 */
class TofuHostKeyStore(private val storageFile: File) {

    @Synchronized
    fun checkKey(host: String, port: Int, keyType: String, keyBytes: ByteArray): KeyStatus {
        val fingerprint = computeSha256Fingerprint(keyBytes)
        val map = readMap()
        val entryKey = makeEntryKey(host, port, keyType)
        val existing = map[entryKey]
        return when {
            existing == null -> KeyStatus.Unknown(entryKey, fingerprint)
            existing == fingerprint -> KeyStatus.Trusted
            else -> KeyStatus.Mismatch(entryKey, fingerprint, existing)
        }
    }

    @Synchronized
    fun trustKey(entryKey: String, sha256Fingerprint: String) {
        val map = readMap().toMutableMap()
        map[entryKey] = sha256Fingerprint
        writeMap(map)
    }

    sealed interface KeyStatus {
        data object Trusted : KeyStatus
        data class Unknown(val entryKey: String, val fingerprint: String) : KeyStatus
        data class Mismatch(val entryKey: String, val fingerprint: String, val expected: String) : KeyStatus
    }

    private fun readMap(): Map<String, String> {
        if (!storageFile.exists()) return emptyMap()
        return try {
            val result = LinkedHashMap<String, String>()
            storageFile.forEachLine(Charsets.UTF_8) { raw ->
                val line = raw.trim()
                if (line.isNotEmpty() && !line.startsWith("#")) {
                    val tabIdx = line.indexOf('\t')
                    if (tabIdx > 0) {
                        val k = line.substring(0, tabIdx)
                        val v = line.substring(tabIdx + 1)
                        result[k] = v
                    }
                }
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeMap(map: Map<String, String>) {
        storageFile.parentFile?.mkdirs()
        val sb = StringBuilder()
        for ((k, v) in map) {
            sb.append(k).append('\t').append(v).append('\n')
        }
        storageFile.writeText(sb.toString(), Charsets.UTF_8)
    }

    companion object {
        fun makeEntryKey(host: String, port: Int, keyType: String): String {
            val normalizedHost = host.trim().lowercase()
            return if (port == 22) "$normalizedHost|$keyType" else "[$normalizedHost]:$port|$keyType"
        }

        fun computeSha256Fingerprint(keyBytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(keyBytes)
            val b64 = Base64.getEncoder().withoutPadding().encodeToString(digest)
            return "SHA256:$b64"
        }
    }
}
