package com.hifi.dacplayer.telegram.mtproto

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material.icons.rounded.CheckCircle
import com.hifi.dacplayer.library.LocalLibraryIndex
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.ui.PlayerController
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoActiveFont
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import java.util.Locale

/**
 * Sección "Telegram (Bots y Chats)" dentro de la pestaña RED.
 * Totalmente independiente del control remoto Bot API ubicado en AUDIO -> DAC & Salida.
 * No precarga, sugiere ni menciona ningún bot de terceros.
 */
@Composable
fun TelegramClientScreen(
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        TelegramTdClient.init(context)
    }

    val activeUser = TelegramTdClient.activeUsername
    if (activeUser != null && TelegramTdClient.authPhase == TdAuthPhase.READY) {
        TelegramMiniChatView(
            username = activeUser,
            controller = controller,
            modifier = modifier
        )
    } else {
        TelegramSetupAndTargetsView(
            onToast = { msg -> controller.showToast(msg) },
            modifier = modifier
        )
    }
}

@Composable
private fun TelegramDisclaimerBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KairoRadii.Control))
            .background(HiFiColors.SurfaceElevated)
            .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = HiFiColors.AccentNowPlaying,
            modifier = Modifier.size(16.dp).padding(top = 1.dp)
        )
        Text(
            text = "Integración no oficial mediante la API de Telegram (MTProto/TDLib). KAIRO Player no está afiliado a Telegram ni a ningún bot, y no aloja ni provee música.",
            color = HiFiColors.TextSecondary,
            fontSize = 10.5.sp,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun TelegramSetupAndTargetsView(
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val phase = TelegramTdClient.authPhase
    val busy = TelegramTdClient.isBusy
    val cacheMb = String.format(Locale.US, "%.1f MB", TelegramTdClient.tempCacheBytes / (1024.0 * 1024.0))

    var showCredsEditor by remember { mutableStateOf(!TelegramBotsStore.hasCredentials()) }
    var apiIdInput by remember(TelegramBotsStore.userApiId) { mutableStateOf(TelegramBotsStore.userApiId) }
    var apiHashInput by remember(TelegramBotsStore.userApiHash) { mutableStateOf(TelegramBotsStore.userApiHash) }
    var showHash by remember { mutableStateOf(false) }

    var phoneInput by remember { mutableStateOf("") }
    var codeInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    var targetUsernameInput by remember { mutableStateOf("") }
    var targetLabelInput by remember { mutableStateOf("") }
    var editingUsername by remember { mutableStateOf<String?>(null) }

    val tgMetrics = rememberKairoWindowMetrics()
    val topInset = com.hifi.dacplayer.ui.LocalKairoTopBarInset.current
    Box(modifier = modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = tgMetrics.contentMaxWidth)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(
                start = if (tgMetrics.isNarrowPhone) 12.dp else 16.dp,
                end = if (tgMetrics.isNarrowPhone) 12.dp else 16.dp,
                top = topInset + 10.dp,
                bottom = 10.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TelegramDisclaimerBanner()

        // 1. Sesión y Autenticación MTProto
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(
                1.dp,
                if (phase == TdAuthPhase.READY) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f)
                else HiFiColors.BorderSubtle
            ),
            shape = RoundedCornerShape(KairoRadii.Card)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TELEGRAM (BOTS Y CHATS)",
                            color = HiFiColors.AccentNowPlaying,
                            fontFamily = KairoMonoFont,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when (phase) {
                                            TdAuthPhase.READY -> HiFiColors.AccentBitPerfect
                                            TdAuthPhase.CONNECTING, TdAuthPhase.WAIT_PHONE, TdAuthPhase.WAIT_CODE, TdAuthPhase.WAIT_PASSWORD -> HiFiColors.AccentDsd
                                            else -> HiFiColors.TextMuted
                                        }
                                    )
                            )
                            Text(
                                text = TelegramTdClient.statusText,
                                color = if (phase == TdAuthPhase.READY) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }
                    IconButton(onClick = { showCredsEditor = !showCredsEditor }) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = "Credenciales API",
                            tint = if (showCredsEditor) HiFiColors.AccentNowPlaying else HiFiColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (showCredsEditor) {
                    Text(
                        text = "Credenciales locales (opcional si ya se definieron en local.properties). Obtenlas en my.telegram.org.",
                        color = HiFiColors.TextMuted,
                        fontSize = 10.5.sp
                    )
                    OutlinedTextField(
                        value = apiIdInput,
                        onValueChange = { apiIdInput = it.filter { ch -> ch.isDigit() } },
                        label = { Text("API ID", fontSize = 11.sp) },
                        singleLine = true,
                        colors = tgFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiHashInput,
                        onValueChange = { apiHashInput = it },
                        label = { Text("API Hash", fontSize = 11.sp) },
                        singleLine = true,
                        visualTransformation = if (showHash) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showHash = !showHash }) {
                                Icon(
                                    imageVector = if (showHash) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = HiFiColors.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        },
                        colors = tgFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            TelegramBotsStore.saveUserCredentials(apiIdInput, apiHashInput)
                            showCredsEditor = false
                            onToast("Credenciales guardadas localmente")
                            TelegramTdClient.startSession(context)
                        },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        border = BorderStroke(1.dp, HiFiColors.AccentNowPlaying),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Guardar credenciales", color = HiFiColors.AccentNowPlaying, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                when (phase) {
                    TdAuthPhase.NEED_CREDENTIALS, TdAuthPhase.DISCONNECTED -> {
                        Button(
                            onClick = { TelegramTdClient.startSession(context) },
                            enabled = !busy,
                            shape = RoundedCornerShape(KairoRadii.Control),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HiFiColors.AccentNowPlaying,
                                contentColor = HiFiColors.AccentOnFill
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Iniciar sesión con tu cuenta", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TdAuthPhase.CONNECTING, TdAuthPhase.LOGGING_OUT -> {
                        LinearProgressIndicator(
                            color = HiFiColors.AccentNowPlaying,
                            trackColor = HiFiColors.SurfaceElevated,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    TdAuthPhase.WAIT_PHONE -> {
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("Teléfono (+país, ej. +521234567890)", fontSize = 11.sp) },
                            singleLine = true,
                            colors = tgFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { TelegramTdClient.submitPhone(phoneInput) },
                            enabled = !busy,
                            shape = RoundedCornerShape(KairoRadii.Control),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HiFiColors.AccentNowPlaying,
                                contentColor = HiFiColors.AccentOnFill
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Enviar código", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TdAuthPhase.WAIT_CODE -> {
                        OutlinedTextField(
                            value = codeInput,
                            onValueChange = { codeInput = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Código de verificación", fontSize = 11.sp) },
                            singleLine = true,
                            colors = tgFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { TelegramTdClient.submitCode(codeInput) },
                            enabled = !busy,
                            shape = RoundedCornerShape(KairoRadii.Control),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HiFiColors.AccentNowPlaying,
                                contentColor = HiFiColors.AccentOnFill
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Verificar código", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TdAuthPhase.WAIT_PASSWORD -> {
                        if (TelegramTdClient.passwordHint.isNotBlank()) {
                            Text("Pista: ${TelegramTdClient.passwordHint}", color = HiFiColors.TextMuted, fontSize = 11.sp)
                        }
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Contraseña 2FA", fontSize = 11.sp) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            colors = tgFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { TelegramTdClient.submitPassword(passwordInput) },
                            enabled = !busy,
                            shape = RoundedCornerShape(KairoRadii.Control),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = HiFiColors.AccentNowPlaying,
                                contentColor = HiFiColors.AccentOnFill
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Confirmar 2FA", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TdAuthPhase.READY -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { TelegramTdClient.clearTempCache(context, onToast) },
                                shape = RoundedCornerShape(KairoRadii.Control),
                                border = BorderStroke(1.dp, HiFiColors.BorderStrong),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.DeleteSweep, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Caché ($cacheMb)", color = HiFiColors.TextPrimary, fontSize = 11.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { TelegramTdClient.logout(context, onToast) },
                                shape = RoundedCornerShape(KairoRadii.Control),
                                border = BorderStroke(1.dp, HiFiColors.AccentError.copy(alpha = 0.65f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Rounded.Logout, null, tint = HiFiColors.AccentError, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Cerrar sesión", color = HiFiColors.AccentError, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }

                if (!TelegramTdClient.errorMessage.isNullOrBlank()) {
                    Text(
                        text = TelegramTdClient.errorMessage!!,
                        color = HiFiColors.AccentWarning,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 2. Gestor neutral de @usernames configurados por el usuario
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
            shape = RoundedCornerShape(KairoRadii.Card)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (editingUsername != null) "EDITAR @${editingUsername}" else "BOTS Y CHATS GUARDADOS",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Agrega manualmente el @username de cualquier bot o chat que elijas usar.",
                    color = HiFiColors.TextMuted,
                    fontSize = 11.sp
                )
                OutlinedTextField(
                    value = targetUsernameInput,
                    onValueChange = { targetUsernameInput = it },
                    label = { Text("@username", fontSize = 11.sp) },
                    singleLine = true,
                    colors = tgFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = targetLabelInput,
                    onValueChange = { targetLabelInput = it },
                    label = { Text("Etiqueta opcional", fontSize = 11.sp) },
                    singleLine = true,
                    colors = tgFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            val clean = TelegramBotsStore.normalizeUsername(targetUsernameInput)
                            if (clean.isBlank()) {
                                onToast("Ingresa un @username válido")
                                return@Button
                            }
                            TelegramBotsStore.addOrUpdateTarget(clean, targetLabelInput, editingUsername)
                            targetUsernameInput = ""
                            targetLabelInput = ""
                            editingUsername = null
                            onToast("Guardado @$clean")
                        },
                        shape = RoundedCornerShape(KairoRadii.Control),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = HiFiColors.AccentNowPlaying,
                            contentColor = HiFiColors.AccentOnFill
                        ),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (editingUsername != null) "Guardar cambios" else "Agregar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (editingUsername != null) {
                        OutlinedButton(
                            onClick = {
                                editingUsername = null
                                targetUsernameInput = ""
                                targetLabelInput = ""
                            },
                            shape = RoundedCornerShape(KairoRadii.Control)
                        ) {
                            Text("Cancelar", color = HiFiColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }

                if (TelegramBotsStore.savedTargets.isEmpty()) {
                    Text(
                        text = "Aún no tienes bots ni chats guardados.",
                        color = HiFiColors.TextMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    TelegramBotsStore.savedTargets.forEach { target ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(HiFiColors.SurfaceElevated)
                                .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                                .clickable {
                                    TelegramTdClient.openTargetByUsername(target.username, onToast)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.displayTitle,
                                    color = HiFiColors.TextPrimary,
                                    fontFamily = KairoActiveFont,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "@${target.username}",
                                    color = HiFiColors.TextMuted,
                                    fontFamily = KairoMonoFont,
                                    fontSize = 10.5.sp
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingUsername = target.username
                                    targetUsernameInput = target.username
                                    targetLabelInput = target.label
                                }
                            ) {
                                Icon(Icons.Rounded.Edit, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    TelegramBotsStore.removeTarget(target.username)
                                    onToast("Eliminado @${target.username}")
                                }
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, null, tint = HiFiColors.AccentError, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(176.dp))
    }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TelegramMiniChatView(
    username: String,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by controller.uiState.collectAsState()
    val localIndex = remember(uiState.libraryTracks) { LocalLibraryIndex(uiState.libraryTracks) }
    var inputText by remember { mutableStateOf("") }
    var viewMode by remember { mutableStateOf("chat") } // chat | music
    var musicQuery by remember { mutableStateOf("") }
    var formatFilter by remember { mutableStateOf("all") } // all | flac | dsd | wav | other
    val msgs = TelegramTdClient.messages
    val busy = TelegramTdClient.isBusy
    val chatAudios = remember(msgs) { msgs.mapNotNull { m -> m.audio?.let { m to it } } }
    val filteredAudios = remember(chatAudios, musicQuery, formatFilter) {
        val q = musicQuery.trim().lowercase(Locale.ROOT)
        chatAudios.filter { (_, a) ->
            val ext = a.extension.uppercase(Locale.ROOT)
            val fmtOk = when (formatFilter) {
                "flac" -> ext == "FLAC"
                "dsd" -> ext in setOf("DSF", "DFF", "DSD")
                "wav" -> ext in setOf("WAV", "AIFF", "ALAC")
                "other" -> ext !in setOf("FLAC", "DSF", "DFF", "DSD", "WAV", "AIFF", "ALAC")
                else -> true
            }
            val qOk = q.isEmpty() ||
                a.fileName.lowercase(Locale.ROOT).contains(q) ||
                a.title.lowercase(Locale.ROOT).contains(q) ||
                a.performer.lowercase(Locale.ROOT).contains(q)
            fmtOk && qOk
        }
    }

    val chatMetrics = rememberKairoWindowMetrics()
    val topInset = com.hifi.dacplayer.ui.LocalKairoTopBarInset.current
    Box(modifier = modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = chatMetrics.contentMaxWidth)
            .fillMaxHeight()
            .padding(
                start = if (chatMetrics.isNarrowPhone) 10.dp else 14.dp,
                end = if (chatMetrics.isNarrowPhone) 10.dp else 14.dp,
                top = topInset + 8.dp,
                bottom = 8.dp
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(KairoRadii.Control))
                .background(HiFiColors.Surface)
                .border(1.dp, HiFiColors.BorderSubtle, RoundedCornerShape(KairoRadii.Control))
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { TelegramTdClient.closeActiveChat() }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, tint = HiFiColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = TelegramTdClient.activeChatTitle.ifBlank { "@$username" },
                    color = HiFiColors.TextPrimary,
                    fontFamily = KairoActiveFont,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "@$username",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 10.sp
                )
            }
            IconButton(onClick = { TelegramTdClient.refreshActiveChat() }) {
                if (busy) {
                    CircularProgressIndicator(color = HiFiColors.AccentNowPlaying, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                } else {
                    Icon(Icons.Rounded.Refresh, null, tint = HiFiColors.TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = { TelegramTdClient.clearTempCache(context) { controller.showToast(it) } }) {
                Icon(Icons.Rounded.DeleteSweep, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(19.dp))
            }
        }

        // Mode toggle: Chat | Música (audio catalog from this chat)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("chat" to "Chat", "music" to "Música (${chatAudios.size})").forEach { (key, label) ->
                val sel = viewMode == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(KairoRadii.Control))
                        .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.Surface)
                        .border(
                            1.dp,
                            if (sel) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle,
                            RoundedCornerShape(KairoRadii.Control)
                        )
                        .clickable { viewMode = key }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                        fontFamily = KairoActiveFont,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        if (viewMode == "music") {
            OutlinedTextField(
                value = musicQuery,
                onValueChange = { musicQuery = it },
                placeholder = { Text("Buscar canción o artista en este chat...", fontSize = 11.5.sp) },
                leadingIcon = { Icon(Icons.Rounded.Search, null, tint = HiFiColors.TextSecondary, modifier = Modifier.size(17.dp)) },
                singleLine = true,
                colors = tgFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("all" to "Todos", "flac" to "FLAC", "dsd" to "DSD", "wav" to "WAV/ALAC", "other" to "MP3/Otros").forEach { (fk, fl) ->
                    val active = formatFilter == fk
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                            .border(1.dp, if (active) HiFiColors.AccentNowPlaying else HiFiColors.BorderSubtle, CircleShape)
                            .clickable { formatFilter = fk }
                            .padding(horizontal = 11.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = fl,
                            color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                            fontFamily = KairoMonoFont,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                OutlinedButton(
                    onClick = { TelegramTdClient.loadOlderMessages { controller.showToast(it) } },
                    enabled = !busy,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 2.dp),
                    border = BorderStroke(1.dp, HiFiColors.BorderStrong),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text("Cargar más", color = HiFiColors.TextPrimary, fontSize = 10.sp)
                }
            }

            if (filteredAudios.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AudioFile, null, tint = HiFiColors.TextMuted, modifier = Modifier.size(34.dp))
                        Text(
                            text = if (chatAudios.isEmpty()) "No hay audios en los mensajes cargados aún" else "Sin coincidencias",
                            color = HiFiColors.TextSecondary,
                            fontSize = 12.5.sp
                        )
                        if (chatAudios.isEmpty()) {
                            OutlinedButton(
                                onClick = { TelegramTdClient.loadOlderMessages { controller.showToast(it) } },
                                enabled = !busy,
                                shape = CircleShape
                            ) {
                                Text("Buscar en mensajes anteriores", fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(filteredAudios, key = { (_, a) -> "tg_cat_${a.fileId}" }) { (_, audio) ->
                        val sizeMb = if (audio.sizeBytes > 0L) String.format(Locale.US, "%.1f MB", audio.sizeBytes / (1024.0 * 1024.0)) else ""
                        val durStr = if (audio.durationSec > 0) String.format(Locale.US, "%d:%02d", audio.durationSec / 60, audio.durationSec % 60) else ""
                        val isHiRes = audio.extension in setOf("FLAC", "WAV", "DSF", "DFF", "ALAC", "WV", "APE", "AIFF")
                        val badgeColor = if (isHiRes) HiFiColors.AccentDsd else HiFiColors.AccentNowPlaying
                        val localMatch = remember(localIndex, audio.title, audio.performer, audio.fileName) {
                            localIndex.findMatch(audio.title, audio.performer, audio.fileName)
                        }
                        val coverBmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
                            initialValue = TelegramTdClient.getCachedCoverBitmap(audio.fileId),
                            key1 = audio.fileId,
                            key2 = audio.coverThumbPath,
                            key3 = audio.localPath
                        ) {
                            if (value == null) {
                                value = TelegramTdClient.loadCoverBitmap(audio, 180)
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(HiFiColors.Surface)
                                .border(
                                    1.dp,
                                    if (localMatch != null) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f) else HiFiColors.BorderSubtle,
                                    RoundedCornerShape(KairoRadii.Control)
                                )
                                .clickable(enabled = !audio.isDownloading) {
                                    if (localMatch != null) {
                                        controller.playTrackFromList(localMatch, uiState.libraryTracks)
                                        controller.showToast("Desde tu biblioteca: ${localMatch.title}")
                                    } else {
                                        TelegramTdClient.downloadAudioFile(audio = audio, onToast = { controller.showToast(it) }) { file ->
                                            val cov = TelegramTdClient.ensureCoverFileForPlayback(context, audio)
                                            controller.playLocalFileWithMetadata(
                                                file = file,
                                                title = audio.title.ifBlank { audio.fileName.substringBeforeLast('.') },
                                                artist = audio.performer.ifBlank { "@$username" },
                                                album = TelegramTdClient.activeChatTitle,
                                                coverFile = cov
                                            )
                                            controller.showToast("Reproduciendo ${audio.title.ifBlank { audio.fileName }}")
                                        }
                                    }
                                }
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(KairoRadii.Artwork))
                                        .background(badgeColor.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = coverBmp
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = audio.title,
                                            contentScale = ContentScale.Crop,
                                            filterQuality = FilterQuality.High,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Text(
                                            text = audio.extension.take(4),
                                            color = badgeColor,
                                            fontFamily = KairoMonoFont,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = audio.title.ifBlank { audio.fileName.substringBeforeLast('.') },
                                        color = HiFiColors.TextPrimary,
                                        fontFamily = KairoActiveFont,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (localMatch != null) {
                                            Text(
                                                text = "✓ En biblioteca",
                                                color = HiFiColors.AccentBitPerfect,
                                                fontFamily = KairoMonoFont,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Text(
                                            text = listOf(audio.performer.ifBlank { "@$username" }, sizeMb, durStr)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" · "),
                                            color = HiFiColors.TextSecondary,
                                            fontSize = 10.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (localMatch != null) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Ya en biblioteca",
                                        tint = HiFiColors.AccentBitPerfect,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    IconButton(
                                        onClick = {
                                            TelegramTdClient.downloadAudioFile(audio = audio, onToast = { controller.showToast(it) }) { file ->
                                                controller.saveLocalAudioToLibrary(
                                                    sourceFile = file,
                                                    displayName = audio.fileName,
                                                    titleHint = audio.title,
                                                    artistHint = audio.performer
                                                ) { _, message -> controller.showToast(message) }
                                            }
                                        },
                                        enabled = !audio.isDownloading,
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Rounded.Download, "Guardar", tint = HiFiColors.TextSecondary, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                            if (audio.isDownloading) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    LinearProgressIndicator(
                                        progress = { audio.progress },
                                        color = HiFiColors.AccentNowPlaying,
                                        trackColor = HiFiColors.SurfaceElevated,
                                        modifier = Modifier.weight(1f).height(3.dp)
                                    )
                                    Text("${(audio.progress * 100f).toInt()}%", color = HiFiColors.AccentNowPlaying, fontFamily = KairoMonoFont, fontSize = 9.5.sp)
                                    Icon(
                                        Icons.Rounded.Close,
                                        "Cancelar",
                                        tint = HiFiColors.AccentError,
                                        modifier = Modifier.size(16.dp).clickable { TelegramTdClient.cancelDownload(audio.fileId) }
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(176.dp)) }
                }
            }
        } else {
        // Send message / search / command bar (explicit user action only)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = { Text("Comando o búsqueda (ej. /start, canción...)", fontSize = 11.5.sp) },
                singleLine = true,
                colors = tgFieldColors(),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(HiFiColors.AccentNowPlaying)
                    .clickable(enabled = inputText.isNotBlank()) {
                        val toSend = inputText
                        inputText = ""
                        TelegramTdClient.sendUserMessage(toSend) { controller.showToast(it) }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, null, tint = HiFiColors.AccentOnFill, modifier = Modifier.size(20.dp))
            }
        }

        if (!TelegramTdClient.infoBanner.isNullOrBlank()) {
            Text(
                text = TelegramTdClient.infoBanner!!,
                color = HiFiColors.AccentDsd,
                fontSize = 11.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(HiFiColors.AccentDsd.copy(alpha = 0.14f))
                    .border(1.dp, HiFiColors.AccentDsd.copy(alpha = 0.40f), RoundedCornerShape(KairoRadii.Control))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            )
        }
        if (!TelegramTdClient.errorMessage.isNullOrBlank()) {
            Text(
                text = TelegramTdClient.errorMessage!!,
                color = HiFiColors.AccentWarning,
                fontSize = 11.sp
            )
        }

        // Messages list
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(msgs, key = { it.id }) { msg ->
                val bg = if (msg.isOutgoing) HiFiColors.AccentNowPlaying.copy(alpha = 0.16f) else HiFiColors.Surface
                val borderCol = if (msg.isOutgoing) HiFiColors.AccentNowPlaying.copy(alpha = 0.40f) else HiFiColors.BorderSubtle
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(KairoRadii.Card))
                        .background(bg)
                        .border(1.dp, borderCol, RoundedCornerShape(KairoRadii.Card))
                        .padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (msg.text.isNotBlank()) {
                        Text(
                            text = msg.text,
                            color = HiFiColors.TextPrimary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }

                    // Audio attachment card
                    val audio = msg.audio
                    if (audio != null) {
                        val localMatch = remember(localIndex, audio.title, audio.performer, audio.fileName) {
                            localIndex.findMatch(audio.title, audio.performer, audio.fileName)
                        }
                        TgAudioCard(
                            audio = audio,
                            isAlreadyInLibrary = localMatch != null,
                            onPlay = {
                                if (localMatch != null) {
                                    controller.playTrackFromList(localMatch, uiState.libraryTracks)
                                    controller.showToast("Desde tu biblioteca: ${localMatch.title}")
                                } else {
                                    TelegramTdClient.downloadAudioFile(
                                        audio = audio,
                                        onToast = { controller.showToast(it) }
                                    ) { file ->
                                        val cov = TelegramTdClient.ensureCoverFileForPlayback(context, audio)
                                        controller.playLocalFileWithMetadata(
                                            file = file,
                                            title = audio.title.ifBlank { audio.fileName.substringBeforeLast('.') },
                                            artist = audio.performer.ifBlank { "@$username" },
                                            album = TelegramTdClient.activeChatTitle,
                                            coverFile = cov
                                        )
                                        controller.showToast("Reproduciendo ${audio.title.ifBlank { audio.fileName }}")
                                    }
                                }
                            },
                            onSave = {
                                if (localMatch != null) {
                                    controller.showToast("Ya está en tu biblioteca (${localMatch.folderName})")
                                } else {
                                    TelegramTdClient.downloadAudioFile(
                                        audio = audio,
                                        onToast = { controller.showToast(it) }
                                    ) { file ->
                                        controller.saveLocalAudioToLibrary(
                                            sourceFile = file,
                                            displayName = audio.fileName,
                                            titleHint = audio.title,
                                            artistHint = audio.performer
                                        ) { _, message ->
                                            controller.showToast(message)
                                        }
                                    }
                                }
                            },
                            onCancel = { TelegramTdClient.cancelDownload(audio.fileId) }
                        )
                    }

                    // Interactive inline keyboard rows
                    if (msg.inlineRows.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            msg.inlineRows.forEach { row ->
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    row.forEach { btn ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(KairoRadii.Control))
                                                .background(HiFiColors.SurfaceElevated)
                                                .border(
                                                    1.dp,
                                                    if (btn.isWebApp) HiFiColors.AccentDsd.copy(alpha = 0.45f)
                                                    else HiFiColors.BorderStrong,
                                                    RoundedCornerShape(KairoRadii.Control)
                                                )
                                                .clickable {
                                                    TelegramTdClient.pressInlineButton(msg.id, btn) {
                                                        controller.showToast(it)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = if (btn.isWebApp) "${btn.text} ↗" else btn.text,
                                                color = if (btn.isWebApp) HiFiColors.AccentDsd else HiFiColors.TextPrimary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(176.dp)) }
        }
        }
    }
    }
}

@Composable
private fun TgAudioCard(
    audio: TgAudioAttachment,
    isAlreadyInLibrary: Boolean = false,
    onPlay: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    val sizeMb = if (audio.sizeBytes > 0L) String.format(Locale.US, "%.1f MB", audio.sizeBytes / (1024.0 * 1024.0)) else ""
    val durStr = if (audio.durationSec > 0) String.format(Locale.US, "%d:%02d", audio.durationSec / 60, audio.durationSec % 60) else ""
    val meta = listOf(audio.extension, sizeMb, durStr).filter { it.isNotBlank() }.joinToString(" · ")
    val isHiRes = audio.extension in setOf("FLAC", "WAV", "DSF", "DFF", "ALAC", "WV", "APE", "AIFF")
    val coverBmp by androidx.compose.runtime.produceState<android.graphics.Bitmap?>(
        initialValue = TelegramTdClient.getCachedCoverBitmap(audio.fileId),
        key1 = audio.fileId,
        key2 = audio.coverThumbPath,
        key3 = audio.localPath
    ) {
        if (value == null) {
            value = TelegramTdClient.loadCoverBitmap(audio, 256)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KairoRadii.Control))
            .background(HiFiColors.SurfaceElevated)
            .border(
                1.dp,
                when {
                    isAlreadyInLibrary -> HiFiColors.AccentBitPerfect.copy(alpha = 0.55f)
                    isHiRes -> HiFiColors.AccentDsd.copy(alpha = 0.45f)
                    else -> HiFiColors.BorderStrong
                },
                RoundedCornerShape(KairoRadii.Control)
            )
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(KairoRadii.Artwork))
                    .background((if (isHiRes) HiFiColors.AccentDsd else HiFiColors.AccentNowPlaying).copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = coverBmp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = audio.title,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = if (isHiRes) HiFiColors.AccentDsd else HiFiColors.AccentNowPlaying,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = audio.title.ifBlank { audio.fileName },
                    color = HiFiColors.TextPrimary,
                    fontFamily = KairoActiveFont,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isAlreadyInLibrary) {
                        Text(
                            text = "✓ En biblioteca",
                            color = HiFiColors.AccentBitPerfect,
                            fontFamily = KairoMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        text = meta,
                        color = if (isHiRes) HiFiColors.AccentDsd else HiFiColors.TextSecondary,
                        fontFamily = KairoMonoFont,
                        fontSize = 10.sp
                    )
                }
            }
        }

        if (audio.isDownloading) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LinearProgressIndicator(
                    progress = { audio.progress },
                    color = HiFiColors.AccentNowPlaying,
                    trackColor = HiFiColors.Background,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${(audio.progress * 100f).toInt()}%",
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = KairoMonoFont,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Cancelar descarga",
                    tint = HiFiColors.AccentError,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { onCancel() }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onPlay,
                enabled = !audio.isDownloading,
                shape = RoundedCornerShape(KairoRadii.Control),
                colors = ButtonDefaults.buttonColors(
                    containerColor = HiFiColors.AccentNowPlaying,
                    contentColor = HiFiColors.AccentOnFill
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reproducir", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            OutlinedButton(
                onClick = onSave,
                enabled = !audio.isDownloading,
                shape = RoundedCornerShape(KairoRadii.Control),
                border = BorderStroke(
                    1.dp,
                    if (isAlreadyInLibrary) HiFiColors.AccentBitPerfect.copy(alpha = 0.6f) else HiFiColors.BorderStrong
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (isAlreadyInLibrary) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = if (isAlreadyInLibrary) HiFiColors.AccentBitPerfect else HiFiColors.TextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (isAlreadyInLibrary) "Guardada" else "Guardar",
                    color = if (isAlreadyInLibrary) HiFiColors.AccentBitPerfect else HiFiColors.TextPrimary,
                    fontSize = 11.5.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun tgFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = HiFiColors.AccentNowPlaying,
    unfocusedBorderColor = HiFiColors.BorderStrong,
    focusedTextColor = HiFiColors.TextPrimary,
    unfocusedTextColor = HiFiColors.TextPrimary,
    focusedLabelColor = HiFiColors.AccentNowPlaying,
    unfocusedLabelColor = HiFiColors.TextMuted
)
