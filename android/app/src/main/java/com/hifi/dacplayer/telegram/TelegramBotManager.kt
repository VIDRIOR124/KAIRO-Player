package com.hifi.dacplayer.telegram

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class TelegramBotConfig(
    val enabled: Boolean = false,
    val botToken: String = "",
    val chatId: String = "",
    val botUsername: String = "",
    val autoNotifyTrack: Boolean = true,
    val remoteControl: Boolean = true
)

data class TelegramStatus(
    val stateLabel: String = "Desconectado",
    val isConnected: Boolean = false,
    val isBusy: Boolean = false,
    val lastError: String? = null
)

/**
 * Integración ligera de Bot de Telegram sin dependencias externas.
 * Permite recibir avisos "Reproduciendo ahora" y controlar la reproducción por comandos
 * (/play, /pause, /next, /prev, /np, /vol <0-100>, /mute, /help) y botones en línea.
 */
object TelegramBotManager {
    private const val PREFS = "kairo_telegram_prefs"
    private const val API_BASE = "https://api.telegram.org/bot"

    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollingJob: Job? = null
    private var lastUpdateId: Long = 0L
    private var lastNotifiedKey: String = ""

    var config by mutableStateOf(TelegramBotConfig())
        private set
    var status by mutableStateOf(TelegramStatus())
        private set

    // Playback callbacks attached by PlayerController
    private var onTogglePlayPause: (() -> Unit)? = null
    private var onSkipNext: (() -> Unit)? = null
    private var onSkipPrevious: (() -> Unit)? = null
    private var onSetVolume: ((Int) -> Unit)? = null
    private var onToggleMute: (() -> Unit)? = null
    private var onGetNowPlaying: (() -> String)? = null

    fun attach(
        context: Context,
        togglePlayPause: () -> Unit,
        skipNext: () -> Unit,
        skipPrevious: () -> Unit,
        setVolume: (Int) -> Unit,
        toggleMute: () -> Unit,
        getNowPlaying: () -> String
    ) {
        appContext = context.applicationContext
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        onTogglePlayPause = togglePlayPause
        onSkipNext = skipNext
        onSkipPrevious = skipPrevious
        onSetVolume = setVolume
        onToggleMute = toggleMute
        onGetNowPlaying = getNowPlaying

        val sp = prefs!!
        config = TelegramBotConfig(
            enabled = sp.getBoolean("enabled", false),
            botToken = sp.getString("bot_token", "") ?: "",
            chatId = sp.getString("chat_id", "") ?: "",
            botUsername = sp.getString("bot_username", "") ?: "",
            autoNotifyTrack = sp.getBoolean("auto_notify_track", true),
            remoteControl = sp.getBoolean("remote_control", true)
        )
        syncPollingState()
    }

    fun detach() {
        pollingJob?.cancel()
        pollingJob = null
        onTogglePlayPause = null
        onSkipNext = null
        onSkipPrevious = null
        onSetVolume = null
        onToggleMute = null
        onGetNowPlaying = null
    }

    fun updateConfig(transform: (TelegramBotConfig) -> TelegramBotConfig) {
        val next = transform(config).let {
            it.copy(
                botToken = it.botToken.trim(),
                chatId = it.chatId.trim()
            )
        }
        config = next
        prefs?.edit()
            ?.putBoolean("enabled", next.enabled)
            ?.putString("bot_token", next.botToken)
            ?.putString("chat_id", next.chatId)
            ?.putString("bot_username", next.botUsername)
            ?.putBoolean("auto_notify_track", next.autoNotifyTrack)
            ?.putBoolean("remote_control", next.remoteControl)
            ?.apply()
        syncPollingState()
    }

    private fun syncPollingState() {
        pollingJob?.cancel()
        pollingJob = null
        val c = config
        if (!c.enabled || c.botToken.isBlank()) {
            status = TelegramStatus(stateLabel = "Desconectado", isConnected = false, isBusy = false)
            return
        }
        if (c.remoteControl) {
            startPolling()
        } else {
            val tag = if (c.botUsername.isNotBlank()) " · @${c.botUsername}" else ""
            status = TelegramStatus(stateLabel = "Listo (solo avisos)$tag", isConnected = true, isBusy = false)
        }
    }

    fun testAndBind(onComplete: ((Boolean, String) -> Unit)? = null) {
        val token = config.botToken.trim()
        if (token.isBlank()) {
            status = TelegramStatus(stateLabel = "Falta token del bot", isConnected = false, lastError = "Pega el token obtenido en @BotFather")
            onComplete?.invoke(false, "Falta token del bot")
            return
        }
        status = TelegramStatus(stateLabel = "Verificando bot...", isConnected = false, isBusy = true)
        ioScope.launch {
            try {
                val me = apiGet(token, "getMe")
                if (!me.optBoolean("ok", false)) {
                    val desc = me.optString("description", "Token inválido")
                    status = TelegramStatus(stateLabel = "Error de conexión", isConnected = false, lastError = desc)
                    withContext(Dispatchers.Main) { onComplete?.invoke(false, desc) }
                    return@launch
                }
                val result = me.optJSONObject("result")
                val username = result?.optString("username", "") ?: ""
                var detectedChat = config.chatId.trim()

                // Auto-detect chat_id from most recent message if user hasn't filled it
                if (detectedChat.isBlank()) {
                    val updates = runCatching { apiGet(token, "getUpdates?timeout=0&limit=10") }.getOrNull()
                    val arr = updates?.optJSONArray("result")
                    if (arr != null && arr.length() > 0) {
                        for (i in arr.length() - 1 downTo 0) {
                            val upd = arr.optJSONObject(i) ?: continue
                            val uid = upd.optLong("update_id", 0L)
                            if (uid >= lastUpdateId) lastUpdateId = uid + 1
                            val msg = upd.optJSONObject("message")
                            val cid = msg?.optJSONObject("chat")?.optLong("id", 0L) ?: 0L
                            if (cid != 0L) {
                                detectedChat = cid.toString()
                                break
                            }
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    updateConfig {
                        it.copy(
                            botUsername = username,
                            chatId = detectedChat,
                            enabled = true
                        )
                    }
                    val label = if (username.isNotBlank()) "Conectado · @$username" else "Conectado"
                    status = TelegramStatus(stateLabel = label, isConnected = true, isBusy = false, lastError = null)
                    val msg = if (detectedChat.isNotBlank()) {
                        "Vinculado con @$username (Chat ID: $detectedChat)"
                    } else {
                        "Bot @$username válido. Envíale /start y pulsa Probar de nuevo para detectar tu Chat ID."
                    }
                    onComplete?.invoke(true, msg)
                }
            } catch (e: Exception) {
                val err = e.message?.take(120) ?: "Error de red"
                status = TelegramStatus(stateLabel = "Sin conexión", isConnected = false, isBusy = false, lastError = err)
                withContext(Dispatchers.Main) { onComplete?.invoke(false, err) }
            }
        }
    }

    fun sendTestMessage(onComplete: ((Boolean, String) -> Unit)? = null) {
        val c = config
        if (c.botToken.isBlank() || c.chatId.isBlank()) {
            val msg = "Configura token y Chat ID (envía /start a tu bot y pulsa Probar y vincular)."
            status = status.copy(lastError = msg)
            onComplete?.invoke(false, msg)
            return
        }
        ioScope.launch {
            val ok = sendControlsMessage(
                token = c.botToken,
                chatId = c.chatId,
                text = "KAIRO Player conectado correctamente.\nUsa /help para ver comandos o controla con los botones:"
            )
            withContext(Dispatchers.Main) {
                if (ok) {
                    onComplete?.invoke(true, "Mensaje de prueba enviado")
                } else {
                    onComplete?.invoke(false, "No se pudo enviar el mensaje (revisa Chat ID)")
                }
            }
        }
    }

    fun notifyTrackChanged(title: String, artist: String, qualityBadge: String) {
        val c = config
        if (!c.enabled || !c.autoNotifyTrack || c.botToken.isBlank() || c.chatId.isBlank()) return
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cleanTitle == "Not Playing") return
        val key = "$cleanTitle|$artist|$qualityBadge"
        if (key == lastNotifiedKey) return
        lastNotifiedKey = key
        ioScope.launch {
            val line = buildString {
                append("Reproduciendo ahora\n")
                append(cleanTitle)
                if (artist.isNotBlank()) append(" — $artist")
                if (qualityBadge.isNotBlank()) append("\n[$qualityBadge]")
            }
            sendControlsMessage(c.botToken, c.chatId, line)
        }
    }

    private fun startPolling() {
        val token = config.botToken.trim()
        if (token.isBlank()) return
        pollingJob = ioScope.launch {
            val tag = if (config.botUsername.isNotBlank()) " · @${config.botUsername}" else ""
            status = TelegramStatus(stateLabel = "Conectado$tag", isConnected = true, isBusy = false)
            while (isActive && config.enabled && config.remoteControl) {
                try {
                    val path = "getUpdates?timeout=20&offset=$lastUpdateId"
                    val json = apiGet(token, path, readTimeoutMs = 28000)
                    if (json.optBoolean("ok", false)) {
                        val arr = json.optJSONArray("result")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val upd = arr.optJSONObject(i) ?: continue
                                val uid = upd.optLong("update_id", 0L)
                                if (uid >= lastUpdateId) lastUpdateId = uid + 1
                                handleUpdate(token, upd)
                            }
                        }
                        if (!status.isConnected) {
                            val bTag = if (config.botUsername.isNotBlank()) " · @${config.botUsername}" else ""
                            status = TelegramStatus(stateLabel = "Conectado$bTag", isConnected = true)
                        }
                    } else {
                        val desc = json.optString("description", "Error de API")
                        status = TelegramStatus(stateLabel = "Error API", isConnected = false, lastError = desc)
                        delay(5000)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    status = status.copy(stateLabel = "Reconectando...", isConnected = false, lastError = e.message?.take(80))
                    delay(4000)
                }
            }
        }
    }

    private suspend fun handleUpdate(token: String, upd: JSONObject) {
        val allowedChat = config.chatId.trim()

        // Inline keyboard callbacks
        val cb = upd.optJSONObject("callback_query")
        if (cb != null) {
            val cbId = cb.optString("id", "")
            val fromChat = cb.optJSONObject("message")?.optJSONObject("chat")?.optLong("id", 0L)?.toString().orEmpty()
            val data = cb.optString("data", "")
            if (allowedChat.isNotBlank() && fromChat != allowedChat) {
                if (cbId.isNotBlank()) answerCallback(token, cbId, "No autorizado")
                return
            }
            when (data) {
                "kairo_prev" -> withContext(Dispatchers.Main) { onSkipPrevious?.invoke() }
                "kairo_pp" -> withContext(Dispatchers.Main) { onTogglePlayPause?.invoke() }
                "kairo_next" -> withContext(Dispatchers.Main) { onSkipNext?.invoke() }
            }
            if (cbId.isNotBlank()) answerCallback(token, cbId, "OK")
            return
        }

        val msg = upd.optJSONObject("message") ?: return
        val chatId = msg.optJSONObject("chat")?.optLong("id", 0L)?.toString().orEmpty()
        val text = msg.optString("text", "").trim()
        if (chatId.isBlank() || text.isBlank()) return

        if (allowedChat.isNotBlank() && chatId != allowedChat) {
            return
        }

        val parts = text.split(Regex("\\s+"), limit = 2)
        val cmd = parts[0].substringBefore("@").lowercase()
        val arg = parts.getOrNull(1)?.trim().orEmpty()

        when (cmd) {
            "/start", "/help" -> {
                val help = "KAIRO Player — Control remoto\n" +
                    "/np — Ver canción actual\n" +
                    "/play o /pause — Reproducir / pausar\n" +
                    "/next — Siguiente\n" +
                    "/prev — Anterior\n" +
                    "/vol <0-100> — Ajustar volumen\n" +
                    "/mute — Silenciar\n" +
                    "Tu Chat ID: $chatId"
                sendControlsMessage(token, chatId, help)
            }
            "/np", "/now" -> {
                val info = withContext(Dispatchers.Main) { onGetNowPlaying?.invoke() ?: "Sin información" }
                sendControlsMessage(token, chatId, info)
            }
            "/play", "/pause", "/pp" -> {
                withContext(Dispatchers.Main) { onTogglePlayPause?.invoke() }
                delay(220)
                val info = withContext(Dispatchers.Main) { onGetNowPlaying?.invoke() ?: "Listo" }
                sendControlsMessage(token, chatId, info)
            }
            "/next" -> {
                withContext(Dispatchers.Main) { onSkipNext?.invoke() }
                delay(320)
                val info = withContext(Dispatchers.Main) { onGetNowPlaying?.invoke() ?: "Siguiente pista" }
                sendControlsMessage(token, chatId, info)
            }
            "/prev" -> {
                withContext(Dispatchers.Main) { onSkipPrevious?.invoke() }
                delay(320)
                val info = withContext(Dispatchers.Main) { onGetNowPlaying?.invoke() ?: "Pista anterior" }
                sendControlsMessage(token, chatId, info)
            }
            "/mute" -> {
                withContext(Dispatchers.Main) { onToggleMute?.invoke() }
                sendTextMessage(token, chatId, "Silencio alternado")
            }
            "/vol" -> {
                val pct = arg.toIntOrNull()?.coerceIn(0, 100)
                if (pct != null) {
                    withContext(Dispatchers.Main) { onSetVolume?.invoke(pct) }
                    sendTextMessage(token, chatId, "Volumen ajustado a $pct%")
                } else {
                    sendTextMessage(token, chatId, "Uso: /vol 0..100")
                }
            }
        }
    }

    private fun apiGet(token: String, path: String, readTimeoutMs: Int = 10000): JSONObject {
        val url = URL("$API_BASE$token/$path")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = readTimeoutMs
        }
        return try {
            val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream ?: return JSONObject())).use { it.readText() }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun apiPostJson(token: String, method: String, payload: JSONObject): Boolean {
        val url = URL("$API_BASE$token/$method")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 10000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        return try {
            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            conn.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun sendTextMessage(token: String, chatId: String, text: String): Boolean {
        val payload = JSONObject()
            .put("chat_id", chatId)
            .put("text", text)
        return apiPostJson(token, "sendMessage", payload)
    }

    private fun sendControlsMessage(token: String, chatId: String, text: String): Boolean {
        val row = JSONArray()
            .put(JSONObject().put("text", "⏮").put("callback_data", "kairo_prev"))
            .put(JSONObject().put("text", "⏯").put("callback_data", "kairo_pp"))
            .put(JSONObject().put("text", "⏭").put("callback_data", "kairo_next"))
        val kb = JSONObject().put("inline_keyboard", JSONArray().put(row))
        val payload = JSONObject()
            .put("chat_id", chatId)
            .put("text", text)
            .put("reply_markup", kb)
        return apiPostJson(token, "sendMessage", payload)
    }

    private fun answerCallback(token: String, callbackQueryId: String, text: String) {
        val payload = JSONObject()
            .put("callback_query_id", callbackQueryId)
            .put("text", text)
        apiPostJson(token, "answerCallbackQuery", payload)
    }
}
