package com.sshnethack.ssh

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class MovementMode {
    VI_KEYS,
    NUMPAD
}

data class SshConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "nethack@alt.org",
    val host: String = "alt.org",
    val port: Int = 22,
    val username: String = "nethack",
    val password: String = "",
    val privateKeyPem: String = "",
    val cols: Int = 80,
    val rows: Int = 24,
    val termType: String = "xterm-256color"
) {
    val displayTarget: String
        get() = if (port == 22) "$username@$host" else "$username@$host:$port"

    companion object {
        val NAO_DEFAULT = SshConfig(
            id = "nao_default",
            name = "nethack@alt.org (NAO Official)",
            host = "alt.org",
            port = 22,
            username = "nethack",
            cols = 80,
            rows = 24,
            termType = "xterm-256color"
        )

        val HARDFOUGHT_US = SshConfig(
            id = "hardfought_us",
            name = "nethack@hardfought.org (US)",
            host = "hardfought.org",
            port = 22,
            username = "nethack",
            cols = 80,
            rows = 24,
            termType = "xterm-256color"
        )
    }
}

data class UserPreferences(
    val movementMode: MovementMode = MovementMode.VI_KEYS,
    val autoFollowCursor: Boolean = true,
    val autoPopupMenus: Boolean = false,
    val tapToMove: Boolean = true,
    val showDpad: Boolean = true
)

class ProfileRepository(context: Context) {

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)

    fun loadProfiles(): List<SshConfig> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return listOf(SshConfig.NAO_DEFAULT, SshConfig.HARDFOUGHT_US)
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<SshConfig>(arr.length() + 1)
            list.add(SshConfig.NAO_DEFAULT)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                if (id == SshConfig.NAO_DEFAULT.id) continue
                list.add(
                    SshConfig(
                        id = id.ifBlank { UUID.randomUUID().toString() },
                        name = obj.optString("name", "Custom SSH"),
                        host = obj.optString("host", "alt.org"),
                        port = obj.optInt("port", 22).coerceIn(1, 65535),
                        username = obj.optString("username", "nethack"),
                        password = obj.optString("password", ""),
                        privateKeyPem = obj.optString("privateKeyPem", ""),
                        cols = obj.optInt("cols", 80).coerceIn(40, 200),
                        rows = obj.optInt("rows", 24).coerceIn(20, 80),
                        termType = obj.optString("termType", "xterm-256color")
                    )
                )
            }
            if (list.size == 1) {
                list.add(SshConfig.HARDFOUGHT_US)
            }
            list
        } catch (_: Exception) {
            listOf(SshConfig.NAO_DEFAULT, SshConfig.HARDFOUGHT_US)
        }
    }

    fun saveCustomProfile(profile: SshConfig) {
        val existing = loadProfiles().filter { it.id != SshConfig.NAO_DEFAULT.id && it.id != profile.id }
        val updated = existing + profile
        persistCustomProfiles(updated)
    }

    fun deleteCustomProfile(id: String) {
        if (id == SshConfig.NAO_DEFAULT.id) return
        val remaining = loadProfiles().filter { it.id != SshConfig.NAO_DEFAULT.id && it.id != id }
        persistCustomProfiles(remaining)
    }

    private fun persistCustomProfiles(profiles: List<SshConfig>) {
        val arr = JSONArray()
        for (p in profiles) {
            val obj = JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("host", p.host)
                put("port", p.port)
                put("username", p.username)
                put("password", p.password)
                put("privateKeyPem", p.privateKeyPem)
                put("cols", p.cols)
                put("rows", p.rows)
                put("termType", p.termType)
            }
            arr.put(obj)
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun loadPreferences(): UserPreferences {
        val modeStr = prefs.getString(KEY_MOVEMENT_MODE, MovementMode.VI_KEYS.name)
        val mode = runCatching { MovementMode.valueOf(modeStr ?: MovementMode.VI_KEYS.name) }
            .getOrDefault(MovementMode.VI_KEYS)
        return UserPreferences(
            movementMode = mode,
            autoFollowCursor = prefs.getBoolean(KEY_AUTO_FOLLOW, true),
            autoPopupMenus = prefs.getBoolean(KEY_AUTO_POPUP_MENUS, false),
            tapToMove = prefs.getBoolean(KEY_TAP_TO_MOVE, true),
            showDpad = prefs.getBoolean(KEY_SHOW_DPAD, true)
        )
    }

    fun savePreferences(userPrefs: UserPreferences) {
        prefs.edit()
            .putString(KEY_MOVEMENT_MODE, userPrefs.movementMode.name)
            .putBoolean(KEY_AUTO_FOLLOW, userPrefs.autoFollowCursor)
            .putBoolean(KEY_AUTO_POPUP_MENUS, userPrefs.autoPopupMenus)
            .putBoolean(KEY_TAP_TO_MOVE, userPrefs.tapToMove)
            .putBoolean(KEY_SHOW_DPAD, userPrefs.showDpad)
            .apply()
    }

    companion object {
        private const val PREFS_FILE = "sshnethack_secure_prefs"
        private const val FALLBACK_PREFS_FILE = "sshnethack_prefs"
        private const val KEY_PROFILES = "custom_profiles_json"
        private const val KEY_MOVEMENT_MODE = "movement_mode"
        private const val KEY_AUTO_FOLLOW = "auto_follow_cursor"
        private const val KEY_AUTO_POPUP_MENUS = "auto_popup_menus"
        private const val KEY_TAP_TO_MOVE = "tap_to_move"
        private const val KEY_SHOW_DPAD = "show_dpad"

        private fun createSecurePrefs(context: Context): SharedPreferences {
            return try {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Exception) {
                context.getSharedPreferences(FALLBACK_PREFS_FILE, Context.MODE_PRIVATE)
            }
        }
    }
}
