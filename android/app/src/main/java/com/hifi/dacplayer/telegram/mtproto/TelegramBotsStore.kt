package com.hifi.dacplayer.telegram.mtproto

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hifi.dacplayer.BuildConfig
import org.json.JSONArray
import org.json.JSONObject

data class SavedTelegramTarget(
    val username: String,
    val label: String = ""
) {
    val displayTitle: String get() = label.ifBlank { "@$username" }
}

/**
 * Almacenamiento exclusivamente local para credenciales opcionales de Telegram API
 * y lista neutral de @usernames (bots/chats/canales) configurados manualmente por el usuario.
 * No incluye ni sugiere ningún bot de terceros.
 */
object TelegramBotsStore {
    private const val PREFS = "kairo_tg_mtproto_prefs"
    private var prefs: SharedPreferences? = null

    var savedTargets by mutableStateOf<List<SavedTelegramTarget>>(emptyList())
        private set
    var userApiId by mutableStateOf("")
        private set
    var userApiHash by mutableStateOf("")
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = sp
        userApiId = sp.getString("user_api_id", "") ?: ""
        userApiHash = sp.getString("user_api_hash", "") ?: ""
        savedTargets = loadTargets(sp)
    }

    fun normalizeUsername(raw: String): String {
        return raw.trim()
            .removePrefix("https://t.me/")
            .removePrefix("http://t.me/")
            .removePrefix("t.me/")
            .removePrefix("@")
            .substringBefore("/")
            .substringBefore("?")
            .trim()
    }

    fun saveUserCredentials(apiId: String, apiHash: String) {
        val cleanId = apiId.trim().filter { it.isDigit() }
        val cleanHash = apiHash.trim()
        userApiId = cleanId
        userApiHash = cleanHash
        prefs?.edit()
            ?.putString("user_api_id", cleanId)
            ?.putString("user_api_hash", cleanHash)
            ?.apply()
    }

    /**
     * Resuelve api_id / api_hash priorizando las credenciales locales del usuario
     * y usando BuildConfig (cargado de local.properties en compilación) como respaldo.
     */
    fun resolveCredentials(): Pair<Int, String> {
        val localId = userApiId.toIntOrNull() ?: 0
        val localHash = userApiHash.trim()
        if (localId > 0 && localHash.isNotBlank()) {
            return localId to localHash
        }
        return BuildConfig.TELEGRAM_API_ID to BuildConfig.TELEGRAM_API_HASH
    }

    fun hasCredentials(): Boolean {
        val (id, hash) = resolveCredentials()
        return id > 0 && hash.isNotBlank()
    }

    fun addOrUpdateTarget(rawUsername: String, label: String, previousUsername: String? = null) {
        val cleanUser = normalizeUsername(rawUsername)
        if (cleanUser.isBlank()) return
        val cleanLabel = label.trim()
        val list = savedTargets.toMutableList()
        if (!previousUsername.isNullOrBlank()) {
            list.removeAll { it.username.equals(previousUsername, ignoreCase = true) }
        }
        val existingIdx = list.indexOfFirst { it.username.equals(cleanUser, ignoreCase = true) }
        val item = SavedTelegramTarget(username = cleanUser, label = cleanLabel)
        if (existingIdx >= 0) {
            list[existingIdx] = item
        } else {
            list.add(item)
        }
        savedTargets = list
        persistTargets(list)
    }

    fun removeTarget(username: String) {
        val list = savedTargets.filterNot { it.username.equals(username, ignoreCase = true) }
        savedTargets = list
        persistTargets(list)
    }

    private fun loadTargets(sp: SharedPreferences): List<SavedTelegramTarget> {
        val raw = sp.getString("saved_targets", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val u = normalizeUsername(obj.optString("username", ""))
                    if (u.isNotBlank()) {
                        add(SavedTelegramTarget(username = u, label = obj.optString("label", "")))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistTargets(list: List<SavedTelegramTarget>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(JSONObject().put("username", t.username).put("label", t.label))
        }
        prefs?.edit()?.putString("saved_targets", arr.toString())?.apply()
    }
}
