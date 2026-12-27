package com.hifi.dacplayer.telegram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii

@Composable
fun TelegramBotCard(
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val cfg = TelegramBotManager.config
    val st = TelegramBotManager.status
    var tokenInput by remember(cfg.botToken) { mutableStateOf(cfg.botToken) }
    var chatIdInput by remember(cfg.chatId) { mutableStateOf(cfg.chatId) }
    var showToken by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
        border = BorderStroke(
            1.dp,
            if (st.isConnected) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f)
            else HiFiColors.BorderSubtle
        ),
        shape = RoundedCornerShape(KairoRadii.Card)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Send,
                        contentDescription = null,
                        tint = if (st.isConnected) HiFiColors.AccentBitPerfect else HiFiColors.AccentNowPlaying,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "BOT DE TELEGRAM",
                            color = HiFiColors.TextPrimary,
                            fontFamily = KairoMonoFont,
                            fontSize = 11.5.sp,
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
                                        when {
                                            st.isConnected -> HiFiColors.AccentBitPerfect
                                            st.isBusy -> HiFiColors.AccentDsd
                                            else -> HiFiColors.TextMuted
                                        }
                                    )
                            )
                            Text(
                                text = st.stateLabel,
                                color = if (st.isConnected) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                Switch(
                    checked = cfg.enabled,
                    onCheckedChange = { on ->
                        TelegramBotManager.updateConfig {
                            it.copy(enabled = on, botToken = tokenInput.trim(), chatId = chatIdInput.trim())
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HiFiColors.AccentOnFill,
                        checkedTrackColor = HiFiColors.AccentNowPlaying,
                        uncheckedThumbColor = HiFiColors.TextMuted,
                        uncheckedTrackColor = HiFiColors.SurfaceElevated
                    )
                )
            }

            Text(
                text = "Controla tu música (/play, /pause, /next, /prev, /np, /vol) y recibe avisos en tu chat privado.",
                color = HiFiColors.TextSecondary,
                fontSize = 11.5.sp
            )

            OutlinedTextField(
                value = tokenInput,
                onValueChange = {
                    tokenInput = it
                    TelegramBotManager.updateConfig { c -> c.copy(botToken = it) }
                },
                label = { Text("Token del bot (@BotFather)", fontSize = 11.sp) },
                placeholder = { Text("123456:ABC-DEF...", fontSize = 11.sp) },
                singleLine = true,
                visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showToken = !showToken }) {
                        Icon(
                            imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = HiFiColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HiFiColors.AccentNowPlaying,
                    unfocusedBorderColor = HiFiColors.BorderStrong,
                    focusedTextColor = HiFiColors.TextPrimary,
                    unfocusedTextColor = HiFiColors.TextPrimary,
                    focusedLabelColor = HiFiColors.AccentNowPlaying,
                    unfocusedLabelColor = HiFiColors.TextMuted
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = chatIdInput,
                onValueChange = {
                    chatIdInput = it
                    TelegramBotManager.updateConfig { c -> c.copy(chatId = it) }
                },
                label = { Text("Chat ID autorizado (opcional, auto-detectable)", fontSize = 11.sp) },
                placeholder = { Text("Envía /start a tu bot y pulsa Probar", fontSize = 11.sp) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = HiFiColors.AccentNowPlaying,
                    unfocusedBorderColor = HiFiColors.BorderStrong,
                    focusedTextColor = HiFiColors.TextPrimary,
                    unfocusedTextColor = HiFiColors.TextPrimary,
                    focusedLabelColor = HiFiColors.AccentNowPlaying,
                    unfocusedLabelColor = HiFiColors.TextMuted
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        TelegramBotManager.updateConfig {
                            it.copy(botToken = tokenInput.trim(), chatId = chatIdInput.trim())
                        }
                        TelegramBotManager.testAndBind { _, msg -> onToast(msg) }
                    },
                    enabled = !st.isBusy,
                    shape = RoundedCornerShape(KairoRadii.Control),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HiFiColors.AccentNowPlaying,
                        contentColor = HiFiColors.AccentOnFill
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    if (st.isBusy) {
                        CircularProgressIndicator(
                            color = HiFiColors.AccentOnFill,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text("Probar y vincular", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }

                OutlinedButton(
                    onClick = {
                        TelegramBotManager.sendTestMessage { _, msg -> onToast(msg) }
                    },
                    shape = RoundedCornerShape(KairoRadii.Control),
                    border = BorderStroke(1.dp, HiFiColors.BorderStrong),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Enviar prueba", color = HiFiColors.TextPrimary, fontSize = 11.5.sp, maxLines = 1)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Avisar cada canción", color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("Envía título, artista y formato al cambiar pista", color = HiFiColors.TextMuted, fontSize = 10.sp)
                }
                Switch(
                    checked = cfg.autoNotifyTrack,
                    onCheckedChange = { on -> TelegramBotManager.updateConfig { it.copy(autoNotifyTrack = on) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HiFiColors.AccentOnFill,
                        checkedTrackColor = HiFiColors.AccentNowPlaying
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Control remoto por comandos", color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("Escucha comandos y botones desde tu chat autorizado", color = HiFiColors.TextMuted, fontSize = 10.sp)
                }
                Switch(
                    checked = cfg.remoteControl,
                    onCheckedChange = { on -> TelegramBotManager.updateConfig { it.copy(remoteControl = on) } },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HiFiColors.AccentOnFill,
                        checkedTrackColor = HiFiColors.AccentNowPlaying
                    )
                )
            }

            if (!st.lastError.isNullOrBlank()) {
                Text(
                    text = st.lastError!!,
                    color = HiFiColors.AccentWarning,
                    fontSize = 10.5.sp
                )
            }

            Spacer(Modifier.height(1.dp))
            Text(
                text = "1. Crea un bot en @BotFather → 2. Pega el token aquí → 3. Envíale /start en Telegram y pulsa Probar y vincular.",
                color = HiFiColors.TextMuted,
                fontSize = 10.sp
            )
        }
    }
}
