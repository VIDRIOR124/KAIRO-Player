package com.hifi.dacplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hifi.dacplayer.connect.ConnectPeer
import com.hifi.dacplayer.ui.theme.HiFiColors

/**
 * Panel completo de HiFi Connect en Android (estilo Spotify Connect):
 * - Lista dispositivos descubiertos en el Wi-Fi (PC Windows / otros Android)
 * - Conexión manual por IP
 * - Control completo de reproducción, volumen, seek y biblioteca remota de la PC
 */
@Composable
fun HiFiConnectDialog(
    uiState: PlayerUiState,
    controller: PlayerController,
    onDismiss: () -> Unit
) {
    var manualIp by remember { mutableStateOf("") }
    var remoteQuery by remember { mutableStateOf("") }
    var pairPinInput by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { controller.refreshConnectAuthUi() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF14141B),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f))
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.Devices,
                        contentDescription = null,
                        tint = HiFiColors.AccentBitPerfect,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "HiFi Connect",
                            color = HiFiColors.TextPrimary,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Este teléfono: ${uiState.localIp}:47821",
                            color = HiFiColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, "Cerrar", tint = HiFiColors.TextSecondary)
                    }
                }

                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 1. Control remoto en vivo si estamos conectados a la PC
                    if (uiState.isControllingRemote) {
                        val snap = uiState.remoteSnapshot
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1C2220)),
                                border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val art = uiState.remoteArtwork
                                        if (art != null) {
                                            Image(
                                                bitmap = art.asImageBitmap(),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))
                                                    .background(HiFiColors.SurfaceElevated),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Rounded.Computer, null, tint = HiFiColors.AccentBitPerfect)
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = AppI18n.trf("connect_controlling", uiState.activeRemotePeer?.deviceName ?: "PC"),
                                                color = HiFiColors.AccentBitPerfect,
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = snap?.title ?: AppI18n.tr("connect_connected"),
                                                color = HiFiColors.TextPrimary,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = snap?.artist.orEmpty().ifBlank { snap?.transportLabel.orEmpty() },
                                                color = HiFiColors.TextSecondary,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    // Seekbar remota
                                    val dur = (snap?.durationMs ?: 0L).coerceAtLeast(1L)
                                    val pos = (snap?.positionMs ?: 0L).coerceIn(0L, dur)
                                    Slider(
                                        value = pos.toFloat() / dur.toFloat(),
                                        onValueChange = { frac -> controller.seekTo((frac * dur) / 1000.0) },
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color.White,
                                            activeTrackColor = HiFiColors.AccentBitPerfect
                                        ),
                                        modifier = Modifier.fillMaxWidth().height(26.dp)
                                    )

                                    // Botones de transporte
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceEvenly,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        IconButton(onClick = { controller.skipPrevious() }) {
                                            Icon(Icons.Rounded.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(28.dp))
                                        }
                                        IconButton(
                                            onClick = { controller.togglePlayPause() },
                                            modifier = Modifier.size(48.dp).clip(CircleShape).background(HiFiColors.AccentBitPerfect)
                                        ) {
                                            Icon(
                                                if (snap?.isPlaying == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                null,
                                                tint = Color.Black,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                        IconButton(onClick = { controller.skipNext() }) {
                                            Icon(Icons.Rounded.SkipNext, null, tint = Color.White, modifier = Modifier.size(28.dp))
                                        }
                                    }

                                    // Volumen remoto de la PC + Dial HUD rotativo táctil
                                    var showRotaryDial by remember { mutableStateOf(false) }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { controller.toggleMute(showHud = false) }, modifier = Modifier.size(32.dp)) {
                                            Icon(
                                                if (snap?.muted == true) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                                null,
                                                tint = Color.White,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Slider(
                                            value = (snap?.volumePercent ?: uiState.volumePercent).toFloat(),
                                            onValueChange = { controller.setVolumePercent(it.toInt(), showHud = false) },
                                            valueRange = 0f..100f,
                                            colors = SliderDefaults.colors(
                                                thumbColor = Color.White,
                                                activeTrackColor = HiFiColors.AccentBitPerfect
                                            ),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "${snap?.volumePercent ?: uiState.volumePercent}%",
                                            color = HiFiColors.TextSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "Dial HUD",
                                            color = if (showRotaryDial) HiFiColors.AccentOnFill else HiFiColors.AccentNowPlaying,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(if (showRotaryDial) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                                .clickable { showRotaryDial = !showRotaryDial }
                                                .padding(horizontal = 7.dp, vertical = 4.dp)
                                        )
                                    }
                                    if (showRotaryDial) {
                                        AnalogVolumeDial(
                                            volumePct = snap?.volumePercent ?: uiState.volumePercent,
                                            onChangeVolume = { controller.setVolumePercent(it, showHud = false) },
                                            modifier = Modifier.align(Alignment.CenterHorizontally)
                                        )
                                    }

                                    // Handoff rápido + Sincronización Wi-Fi
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = { controller.handoffPullFromPc() },
                                            colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentBitPerfect),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(AppI18n.tr("connect_pull_phone"), color = Color.Black, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { controller.syncCollectionsWithRemote() },
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f))
                                        ) {
                                            Text(AppI18n.tr("connect_sync_playlists"), color = HiFiColors.AccentBitPerfect, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (uiState.connectPeers.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { controller.handoffPushToPc() },
                                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(AppI18n.tr("connect_push_pc"), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { controller.syncCollectionsWithRemote() },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, HiFiColors.BorderSubtle)
                                ) {
                                    Text(AppI18n.tr("connect_sync"), color = HiFiColors.TextPrimary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    // 2. Selector de dispositivo activo
                    item {
                        Text(
                            AppI18n.tr("connect_available_devices"),
                            color = HiFiColors.TextMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
                            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(AppI18n.tr("connect_lan_pin"), color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(AppI18n.tr("connect_lan_pin_sub"), color = HiFiColors.TextSecondary, fontSize = 11.sp)
                                    }
                                    Text(
                                        text = uiState.connectPin.ifBlank { "------" },
                                        color = HiFiColors.AccentBitPerfect,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(HiFiColors.SurfaceElevated)
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    IconButton(onClick = { controller.regenerateConnectPin() }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Rounded.Refresh, "Generar nuevo PIN", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (uiState.localIp.isNotBlank() && uiState.connectPin.isNotBlank()) {
                                    val pairUri = remember(uiState.localIp, uiState.connectPin) {
                                        "kairo://pair?ip=${uiState.localIp}&port=47821&pin=${uiState.connectPin}&name=Android"
                                    }
                                    val qrBmp = remember(pairUri) { KairoStudio.generateQrBitmap(pairUri, 200) }
                                    var qrPaste by remember { mutableStateOf("") }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Image(
                                            bitmap = qrBmp.asImageBitmap(),
                                            contentDescription = "QR HiFi Connect",
                                            modifier = Modifier.size(84.dp).clip(RoundedCornerShape(4.dp))
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            OutlinedTextField(
                                                value = qrPaste,
                                                onValueChange = { qrPaste = it },
                                                placeholder = { Text("Pegar kairo://pair?...", fontSize = 11.sp) },
                                                singleLine = true,
                                                shape = RoundedCornerShape(4.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Button(
                                                onClick = { if (controller.pairFromQrUri(qrPaste)) qrPaste = "" },
                                                shape = RoundedCornerShape(4.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying, contentColor = HiFiColors.AccentOnFill),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) { Text("Vincular URI QR", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                        }
                                    }
                                }
                                if (uiState.trustedDevices.isNotEmpty()) {
                                    Text(AppI18n.trf("connect_trusted_devices", uiState.trustedDevices.size), color = HiFiColors.TextMuted, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                                    uiState.trustedDevices.forEach { (devId, devName) ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(HiFiColors.SurfaceElevated)
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(devName, color = HiFiColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                            Text(
                                                AppI18n.tr("connect_forget"),
                                                color = HiFiColors.AccentWarning,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.clickable { controller.revokeTrustedDevice(devId) }.padding(4.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    uiState.pendingPairPeer?.let { targetPeer ->
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = HiFiColors.AccentNowPlaying.copy(alpha = 0.12f)),
                                border = BorderStroke(1.dp, HiFiColors.AccentNowPlaying),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(AppI18n.trf("connect_pair_with", targetPeer.deviceName), color = HiFiColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(AppI18n.tr("connect_pair_desc"), color = HiFiColors.TextSecondary, fontSize = 11.sp)
                                    OutlinedTextField(
                                        value = pairPinInput,
                                        onValueChange = { pairPinInput = it },
                                        placeholder = { Text(AppI18n.tr("connect_pin_hint"), fontSize = 12.sp) },
                                        visualTransformation = PasswordVisualTransformation(),
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                val pin = pairPinInput.trim()
                                                if (pin.isNotBlank()) {
                                                    controller.pairWithPeer(targetPeer, pin)
                                                    pairPinInput = ""
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(AppI18n.tr("connect_pair_btn"), color = Color.Black, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(onClick = { pairPinInput = ""; controller.cancelPendingPair() }) {
                                            Text(AppI18n.tr("common_cancel"), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val isLocal = !uiState.isControllingRemote
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isLocal) HiFiColors.AccentBitPerfect.copy(alpha = 0.14f) else HiFiColors.Surface
                            ),
                            border = BorderStroke(1.dp, if (isLocal) HiFiColors.AccentBitPerfect else HiFiColors.BorderSubtle),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                controller.selectConnectPeer(null)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Smartphone,
                                    null,
                                    tint = if (isLocal) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(AppI18n.tr("connect_this_phone"), color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        if (uiState.isDacConnected) AppI18n.tr("connect_usb_active") else uiState.systemOutput.deviceName,
                                        color = HiFiColors.TextSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                                if (isLocal) {
                                    Text(AppI18n.tr("common_active"), color = HiFiColors.AccentBitPerfect, fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    items(uiState.connectPeers, key = { it.deviceId }) { peer ->
                        val active = uiState.activeRemotePeer?.deviceId == peer.deviceId
                        val isSaved = uiState.savedPeers.any { it.deviceId == peer.deviceId }
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (active) HiFiColors.AccentBitPerfect.copy(alpha = 0.14f) else HiFiColors.Surface
                            ),
                            border = BorderStroke(1.dp, if (active) HiFiColors.AccentBitPerfect else HiFiColors.BorderSubtle),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                controller.selectConnectPeer(peer)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    if (peer.platform == "WINDOWS") Icons.Rounded.Computer else Icons.Rounded.Smartphone,
                                    null,
                                    tint = if (active) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(peer.deviceName, color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${peer.ip} · ${peer.dacName.ifBlank { peer.platform }}",
                                        color = HiFiColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = if (isSaved) AppI18n.tr("connect_forget") else AppI18n.tr("connect_save"),
                                    color = if (isSaved) HiFiColors.AccentWarning else HiFiColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(HiFiColors.SurfaceElevated)
                                        .clickable {
                                            if (isSaved) controller.forgetSavedPeer(peer.deviceId)
                                            else controller.saveConnectPeer(peer)
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (active) AppI18n.tr("connect_controlling_badge") else AppI18n.tr("connect_connect_badge"),
                                    color = if (active) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    if (uiState.savedPeers.isNotEmpty()) {
                        item {
                            Text(
                                AppI18n.trf("connect_saved_devices", uiState.savedPeers.size),
                                color = HiFiColors.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        items(uiState.savedPeers, key = { "saved_${it.deviceId}" }) { sp ->
                            val active = uiState.activeRemotePeer?.deviceId == sp.deviceId
                            val online = uiState.connectPeers.any { it.deviceId == sp.deviceId }
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (active) HiFiColors.AccentBitPerfect.copy(alpha = 0.14f) else HiFiColors.Surface
                                ),
                                border = BorderStroke(1.dp, if (active) HiFiColors.AccentBitPerfect else HiFiColors.BorderSubtle),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable {
                                    controller.connectSavedPeer(sp)
                                }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (sp.platform == "WINDOWS") Icons.Rounded.Computer else Icons.Rounded.Smartphone,
                                        null,
                                        tint = if (active) HiFiColors.AccentBitPerfect else if (online) HiFiColors.AccentPcm else HiFiColors.TextMuted
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(sp.deviceName, color = HiFiColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${sp.ip}:${sp.port} · ${if (online) AppI18n.tr("connect_online") else AppI18n.tr("connect_saved")}",
                                            color = HiFiColors.TextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = AppI18n.tr("connect_forget"),
                                        color = HiFiColors.AccentWarning,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(HiFiColors.SurfaceElevated)
                                            .clickable { controller.forgetSavedPeer(sp.deviceId) }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    TextButton(
                                        onClick = {
                                            controller.openRemoteLibraryFullScreen(
                                                ConnectPeer(
                                                    deviceId = sp.deviceId,
                                                    deviceName = sp.deviceName,
                                                    platform = sp.platform,
                                                    ip = sp.ip,
                                                    port = sp.port,
                                                    dacName = sp.dacName,
                                                    isPlaying = false,
                                                    trackTitle = "",
                                                    trackArtist = "",
                                                    lastSeenMs = System.currentTimeMillis()
                                                )
                                            )
                                            onDismiss()
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp)
                                    ) {
                                        Text("Biblioteca", color = HiFiColors.AccentBitPerfect, fontSize = 11.sp)
                                    }
                                    Text(
                                        if (active) AppI18n.tr("connect_controlling_badge") else AppI18n.tr("connect_connect_badge"),
                                        color = if (active) HiFiColors.AccentBitPerfect else HiFiColors.AccentPcm,
                                        fontSize = 10.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    // 3. Conectar manualmente por IP de la PC
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = manualIp,
                                onValueChange = { manualIp = it },
                                placeholder = { Text(AppI18n.tr("connect_pc_ip_hint"), fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    if (manualIp.isNotBlank()) {
                                        controller.addManualPeerIp(manualIp)
                                        manualIp = ""
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentPcm),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("IP", fontSize = 12.sp)
                            }
                        }
                    }

                    // 4. Acceso dedicado a pantalla completa para navegar la biblioteca remota de la PC
                    val libraryPeer = uiState.activeRemotePeer ?: uiState.browsedRemotePeer
                    if (libraryPeer != null) {
                        item {
                            Button(
                                onClick = {
                                    controller.openRemoteLibraryFullScreen(libraryPeer)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = HiFiColors.AccentBitPerfect.copy(alpha = 0.2f),
                                    contentColor = HiFiColors.AccentBitPerfect
                                ),
                                border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Rounded.LibraryMusic, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Explorar biblioteca de ${libraryPeer.deviceName}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 4b. Biblioteca remota en línea (reemplazada por RemoteLibraryScreen)
                    if (libraryPeer != null && false && (uiState.remoteLibrary.isNotEmpty() || remoteQuery.isNotBlank())) {
                        item {
                            LaunchedEffect(remoteQuery, libraryPeer.deviceId) {
                                if (remoteQuery.isNotBlank()) controller.searchRemoteLibrary(remoteQuery)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                AppI18n.trf("connect_library_on", libraryPeer.deviceName.uppercase(), uiState.remoteLibrary.size),
                                color = HiFiColors.TextMuted,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = remoteQuery,
                                onValueChange = {
                                    remoteQuery = it
                                    if (it.isBlank()) controller.searchRemoteLibrary("")
                                },
                                placeholder = { Text(AppI18n.tr("connect_search_pc"), fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        val filtered = uiState.remoteLibrary.filter {
                            remoteQuery.isBlank() || it.title.contains(remoteQuery, true) ||
                                it.artist.contains(remoteQuery, true) || it.album.contains(remoteQuery, true)
                        }
                        val localKeys = uiState.libraryTracks.map {
                            "${it.title.lowercase().trim()}|${it.artist.lowercase().trim()}"
                        }.toSet()
                        item {
                            if (uiState.bulkSyncStatus != null) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(HiFiColors.Surface)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(uiState.bulkSyncStatus, color = HiFiColors.AccentBitPerfect, fontFamily = FontFamily.Monospace, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    LinearProgressIndicator(
                                        progress = { uiState.bulkSyncProgress },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                        color = HiFiColors.AccentBitPerfect,
                                        trackColor = HiFiColors.SurfaceElevated
                                    )
                                }
                            } else if (filtered.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { controller.syncBulkFromRemotePeer(filtered) },
                                    border = BorderStroke(1.dp, HiFiColors.AccentBitPerfect.copy(alpha = 0.6f)),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Rounded.Download, "Sincronizar a almacenamiento local", tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (remoteQuery.isBlank()) AppI18n.trf("connect_sync_lib", filtered.size) else AppI18n.trf("connect_sync_filtered", filtered.size),
                                        color = HiFiColors.AccentBitPerfect,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        items(filtered, key = { "rpc_${it.id}" }) { item ->
                            val badgeText = item.quality.ifBlank { item.extension.uppercase() }
                            val isStreaming = uiState.streamingRemoteTrackId == item.id
                            val dlState = uiState.lanDownloads[item.id]
                            val isDownloaded = dlState?.status == com.hifi.dacplayer.repo.DownloadStatus.COMPLETED ||
                                "${item.title.lowercase().trim()}|${item.artist.lowercase().trim()}" in localKeys
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(HiFiColors.Surface)
                                    .clickable {
                                        if (uiState.isControllingRemote) controller.playRemoteTrack(item.id)
                                        else controller.playRemoteTrackLocally(item, filtered)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.PlayArrow, null, tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = HiFiColors.TextPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (badgeText.isNotBlank()) "${item.artist} · $badgeText" else item.artist,
                                        color = HiFiColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(HiFiColors.AccentPcm.copy(alpha = 0.14f))
                                        .clickable(enabled = !isStreaming) { controller.playRemoteTrackLocally(item, filtered) }
                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isStreaming) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 1.6.dp,
                                            color = HiFiColors.AccentPcm
                                        )
                                    } else {
                                        Text(
                                            text = AppI18n.tr("connect_on_phone"),
                                            color = HiFiColors.AccentPcm,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { if (dlState?.status != com.hifi.dacplayer.repo.DownloadStatus.DOWNLOADING) controller.downloadRemotePeerTrack(item) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    when {
                                        dlState?.status == com.hifi.dacplayer.repo.DownloadStatus.DOWNLOADING -> {
                                            CircularProgressIndicator(
                                                progress = { dlState.progress.coerceIn(0f, 1f) },
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = HiFiColors.AccentBitPerfect
                                            )
                                        }
                                        isDownloaded -> {
                                            Icon(Icons.Rounded.CheckCircle, "Descargada", tint = HiFiColors.AccentBitPerfect, modifier = Modifier.size(18.dp))
                                        }
                                        else -> {
                                            Icon(Icons.Rounded.Download, "Descargar al teléfono", tint = HiFiColors.TextSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                                if (uiState.isControllingRemote) {
                                    IconButton(onClick = { controller.addRemoteTrackToQueue(item.id) }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Cola", tint = HiFiColors.TextMuted, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
