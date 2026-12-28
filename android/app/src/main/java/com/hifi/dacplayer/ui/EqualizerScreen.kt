package com.hifi.dacplayer.ui

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.audio.EqFilterType
import com.hifi.dacplayer.audio.EqPresets
import com.hifi.dacplayer.audio.EqState
import com.hifi.dacplayer.audio.freqToLogFraction
import com.hifi.dacplayer.audio.logFractionToFreq
import com.hifi.dacplayer.dsp.AutoEqRepository
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.rememberKairoWindowMetrics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * ════════════════════════════════════════════════════════════════════════════
 * EqualizerScreen — Ecualizador Paramétrico 64-bit estilo Neutron Player
 * ════════════════════════════════════════════════════════════════════════════
 */
@Composable
fun EqualizerScreen(
    uiState: PlayerUiState,
    controller: PlayerController,
    modifier: Modifier = Modifier
) {
    val eq = uiState.eqState
    val context = LocalContext.current
    var selectedBandIndex by remember { mutableIntStateOf(0) }
    var rangeDb by remember { mutableFloatStateOf(16f) }
    var showAbxDialog by remember { mutableStateOf(false) }
    val selectedBand = eq.bands.getOrElse(selectedBandIndex) { eq.bands.first() }
    val isDsdBypassed = uiState.dsdStatus.isActive && !uiState.dsdStatus.isPcmContainer
    if (showAbxDialog) {
        AbxBlindTestDialog(uiState = uiState, controller = controller, onDismiss = { showAbxDialog = false })
    }

    val importApoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val txt = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                var fileName = "Perfil APO"
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val raw = c.getString(0) ?: ""
                        if (raw.isNotBlank()) fileName = raw.substringBeforeLast('.')
                    }
                }
                if (AutoEqRepository.parseParametricEqTxt(txt, fileName) != null) {
                    controller.importAutoEqTxt(fileName, txt)
                    Toast.makeText(context, "EQ APO cargado: $fileName", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Formato Equalizer APO (.txt) no reconocido", Toast.LENGTH_SHORT).show()
                }
            }.onFailure {
                Toast.makeText(context, "No se pudo leer el archivo .txt", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val exportApoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val content = AutoEqRepository.exportParametricEqTxt(eq)
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(content) }
                Toast.makeText(context, "Perfil Equalizer APO (.txt) guardado", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Error al guardar el archivo .txt", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val eqMetrics = rememberKairoWindowMetrics()
    val topInset = LocalKairoTopBarInset.current
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = eqMetrics.contentMaxWidth)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(
                start = if (eqMetrics.isNarrowPhone) 10.dp else 14.dp,
                end = if (eqMetrics.isNarrowPhone) 10.dp else 14.dp,
                top = topInset + 12.dp,
                bottom = 12.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header con Switch Maestro: BIT-PERFECT BYPASS <-> 64-BIT DSP EQ
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(
                1.dp,
                if (!eq.enabled || isDsdBypassed) HiFiColors.AccentBitPerfect.copy(alpha = 0.45f)
                else HiFiColors.AccentNowPlaying.copy(alpha = 0.55f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = if (eq.enabled && !isDsdBypassed) HiFiColors.AccentNowPlaying else HiFiColors.AccentBitPerfect,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isDsdBypassed -> AppI18n.tr("eq_dsd_bypass")
                            eq.enabled -> AppI18n.tr("eq_active")
                            else -> AppI18n.tr("eq_bypass")
                        },
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (eq.enabled && !isDsdBypassed) HiFiColors.AccentNowPlaying else HiFiColors.AccentBitPerfect
                    )
                    Text(
                        text = if (isDsdBypassed) {
                            AppI18n.tr("eq_dsd_desc")
                        } else {
                            AppI18n.trf("eq_preset_desc", eq.presetName)
                        },
                        fontSize = 11.sp,
                        color = HiFiColors.TextSecondary
                    )
                }
                Switch(
                    checked = eq.enabled,
                    onCheckedChange = { controller.toggleEqEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HiFiColors.AccentOnFill,
                        checkedTrackColor = HiFiColors.AccentNowPlaying,
                        uncheckedThumbColor = HiFiColors.AccentBitPerfect,
                        uncheckedTrackColor = HiFiColors.SurfaceElevated
                    )
                )
            }
        }

        // 1b. Buscador AutoEQ por modelo de audífonos / IEMs + Importar .txt squig.link
        AutoEqHeadphoneFinderCard(uiState = uiState, controller = controller)

        // 1c. Gapless & ReplayGain (Off = Bit-Perfect)
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(AppI18n.tr("eq_gapless_title"), color = HiFiColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(AppI18n.tr("eq_gapless_sub"), color = HiFiColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = uiState.gaplessEnabled,
                        onCheckedChange = { controller.setGaplessEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = HiFiColors.AccentOnFill, checkedTrackColor = HiFiColors.AccentBitPerfect)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(AppI18n.tr("eq_replaygain"), color = HiFiColors.TextSecondary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    listOf("OFF", "TRACK", "ALBUM").forEach { mode ->
                        val active = uiState.replayGainMode == mode
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                .clickable { controller.setReplayGainMode(mode) }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = when (mode) {
                                    "OFF" -> AppI18n.tr("eq_rg_off")
                                    "TRACK" -> AppI18n.tr("eq_rg_track")
                                    else -> AppI18n.tr("eq_rg_album")
                                },
                                color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                // Selector de idioma extensible (ES / EN / PT / FR)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(AppI18n.tr("lang_title"), color = HiFiColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AppLanguage.entries.forEach { lang ->
                            val active = AppI18n.currentLang == lang
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                    .clickable { AppI18n.setLanguage(context, lang) }
                                    .padding(vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = lang.label,
                                    color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Gráfica Pro-Q 4 interactiva (arrastra nodos Freq/dB, escala ±6/±12/±16 dB)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(6f to "±6 dB", 12f to "±12 dB", 16f to "±16 dB").forEach { (rVal, rLbl) ->
                val sel = rangeDb == rVal
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (sel) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                        .clickable { rangeDb = rVal }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(rLbl, color = if (sel) HiFiColors.AccentOnFill else HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated)
                    .clickable { showAbxDialog = true }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) { Text("ABX", color = HiFiColors.AccentDsd, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated)
                    .clickable {
                        val ok = KairoStudio.saveEqCardPng(context, eq)
                        Toast.makeText(context, if (ok) "Tarjeta EQ (PNG + QR) guardada en Pictures/KAIRO" else "Error guardando tarjeta", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) { Text("QR PNG", color = HiFiColors.AccentNowPlaying, fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        }
        FrequencyResponseGraph(
            eq = eq,
            selectedBandIndex = selectedBandIndex,
            isDsdBypassed = isDsdBypassed,
            rangeDb = rangeDb,
            onSelectBand = { selectedBandIndex = it },
            onDragBand = { idx, newFreq, newGain ->
                val b = eq.bands.getOrNull(idx) ?: return@FrequencyResponseGraph
                controller.updateEqBand(b.copy(freqHz = newFreq, gainDb = newGain, enabled = true))
            }
        )

        // 2b. Barra de archivos Equalizer APO (.txt) + Auto-Headroom
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated)
                    .clickable { importApoLauncher.launch(arrayOf("text/plain", "*/*")) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(AppI18n.tr("eq_load_apo"), color = HiFiColors.AccentPcm, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated)
                    .clickable {
                        val safe = eq.presetName.replace(Regex("[^a-zA-Z0-9_-]+"), "_")
                        exportApoLauncher.launch("KAIRO_EQ_${safe}.txt")
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(AppI18n.tr("eq_export_apo"), color = HiFiColors.AccentDsd, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(HiFiColors.SurfaceElevated)
                    .clickable {
                        var peak = 0.0
                        for (i in 0..140) {
                            val freq = logFractionToFreq(i / 140f)
                            peak = max(peak, eq.computeCombinedMagnitudeDb(freq))
                        }
                        val autoPre = if (peak > 0.1) (-ceil((peak + 0.3) * 10.0) / 10.0).coerceIn(-15.0, 0.0) else 0.0
                        controller.updateEqPreamp(autoPre)
                        Toast.makeText(context, String.format("Preamp: %+.1f dB (0 clipping)", autoPre), Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(AppI18n.tr("eq_auto_headroom"), color = HiFiColors.AccentBitPerfect, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
        }

        // 3. Carrusel de Presets
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EqPresets.all.forEach { (name, _) ->
                val active = eq.presetName == name && (name != "Flat (Bypass)" || !eq.enabled)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                        .clickable { controller.applyEqPreset(name) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = name,
                        color = if (active) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        // 4. Preamp Global Anti-Clipping
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppI18n.tr("eq_preamp"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = HiFiColors.TextSecondary
                    )
                    Text(
                        text = String.format("%+.1f dB", eq.preampDb),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (eq.preampDb <= 0.0) HiFiColors.AccentPcm else HiFiColors.AccentWarning
                    )
                }
                Slider(
                    value = eq.preampDb.toFloat(),
                    onValueChange = { controller.updateEqPreamp((it * 2f).roundToInt() / 2.0) },
                    valueRange = -15f..6f,
                    colors = SliderDefaults.colors(
                        thumbColor = HiFiColors.AccentPcm,
                        activeTrackColor = HiFiColors.AccentPcm,
                        inactiveTrackColor = HiFiColors.SurfaceElevated
                    )
                )
            }
        }

        // 5. Selector de Banda B1..B10
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            eq.bands.forEachIndexed { idx, band ->
                val isSelected = idx == selectedBandIndex
                val freqStr = if (band.freqHz >= 1000.0) {
                    String.format("%.1fk", band.freqHz / 1000.0).replace(".0k", "k")
                } else {
                    band.freqHz.roundToInt().toString()
                }
                Column(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            when {
                                isSelected -> HiFiColors.AccentNowPlaying.copy(alpha = 0.22f)
                                band.enabled -> HiFiColors.SurfaceElevated
                                else -> HiFiColors.Surface
                            }
                        )
                        .clickable { selectedBandIndex = idx }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "B${idx + 1}",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (isSelected) HiFiColors.AccentNowPlaying else HiFiColors.TextPrimary
                    )
                    Text(
                        text = freqStr,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = HiFiColors.TextSecondary
                    )
                    Text(
                        text = String.format("%+.1f", band.gainDb),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        color = if (band.enabled) HiFiColors.AccentDsd else HiFiColors.TextMuted
                    )
                }
            }
        }

        // 6. Editor Paramétrico Fino de la Banda Seleccionada
        Card(
            colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
            border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = AppI18n.trf("eq_band_label", selectedBand.index + 1, selectedBand.type.fullName.uppercase()),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = HiFiColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        val soloActive = uiState.eqSoloBand == selectedBand.index
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (soloActive) HiFiColors.AccentDsd else HiFiColors.SurfaceElevated)
                                .clickable { controller.setEqSoloBand(if (soloActive) -1 else selectedBand.index) }
                                .padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            Text(
                                "SOLO",
                                color = if (soloActive) HiFiColors.AccentOnFill else HiFiColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Switch(
                            checked = selectedBand.enabled,
                            onCheckedChange = { en ->
                                controller.updateEqBand(selectedBand.copy(enabled = en))
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = HiFiColors.AccentOnFill,
                                checkedTrackColor = HiFiColors.AccentNowPlaying
                            )
                        )
                    }
                }

                // Tipo de filtro (PK, LS, HS, LP, HP)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EqFilterType.entries.forEach { ft ->
                        val isType = selectedBand.type == ft
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(if (isType) HiFiColors.AccentNowPlaying else HiFiColors.SurfaceElevated)
                                .clickable { controller.updateEqBand(selectedBand.copy(type = ft)) }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ft.shortLabel,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = if (isType) Color.White else HiFiColors.TextSecondary
                            )
                        }
                    }
                }

                // Frecuencia (Logarítmica 20 Hz .. 20 kHz) + ajuste fino
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(AppI18n.tr("eq_freq"), fontSize = 12.sp, color = HiFiColors.TextSecondary)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val stepHz = if (selectedBand.freqHz >= 1000.0) 50.0 else if (selectedBand.freqHz >= 200.0) 10.0 else 5.0
                        Box(
                            modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                .clickable { controller.updateEqBand(selectedBand.copy(freqHz = (selectedBand.freqHz - stepHz).coerceIn(20.0, 20000.0))) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("−", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                        Text(
                            text = "${selectedBand.freqHz.roundToInt()} Hz",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = HiFiColors.TextPrimary
                        )
                        Box(
                            modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                .clickable { controller.updateEqBand(selectedBand.copy(freqHz = (selectedBand.freqHz + stepHz).coerceIn(20.0, 20000.0))) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("+", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                    }
                }
                Slider(
                    value = freqToLogFraction(selectedBand.freqHz),
                    onValueChange = { frac ->
                        val hz = logFractionToFreq(frac).roundToInt().toDouble()
                        controller.updateEqBand(selectedBand.copy(freqHz = hz))
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = HiFiColors.AccentNowPlaying,
                        activeTrackColor = HiFiColors.AccentNowPlaying,
                        inactiveTrackColor = HiFiColors.SurfaceElevated
                    )
                )

                // Ganancia (-15 .. +15 dB) + ajuste fino ±0.1 dB
                val gainApplicable = selectedBand.type != EqFilterType.LOW_PASS &&
                    selectedBand.type != EqFilterType.HIGH_PASS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(AppI18n.tr("eq_gain"), fontSize = 12.sp, color = HiFiColors.TextSecondary)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (gainApplicable) {
                            Box(
                                modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                    .clickable { controller.updateEqBand(selectedBand.copy(gainDb = ((selectedBand.gainDb - 0.1) * 10.0).roundToInt().div(10.0).coerceIn(-15.0, 15.0))) }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) { Text("−", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                        }
                        Text(
                            text = if (gainApplicable) String.format("%+.1f dB", selectedBand.gainDb) else "N/A",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = HiFiColors.AccentDsd
                        )
                        if (gainApplicable) {
                            Box(
                                modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                    .clickable { controller.updateEqBand(selectedBand.copy(gainDb = ((selectedBand.gainDb + 0.1) * 10.0).roundToInt().div(10.0).coerceIn(-15.0, 15.0))) }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) { Text("+", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                Slider(
                    value = selectedBand.gainDb.toFloat(),
                    onValueChange = { g ->
                        val rounded = (g * 10f).roundToInt() / 10.0
                        controller.updateEqBand(selectedBand.copy(gainDb = rounded))
                    },
                    valueRange = -15f..15f,
                    enabled = gainApplicable,
                    colors = SliderDefaults.colors(
                        thumbColor = HiFiColors.AccentDsd,
                        activeTrackColor = HiFiColors.AccentDsd,
                        inactiveTrackColor = HiFiColors.SurfaceElevated
                    )
                )

                // Factor Q (0.1 .. 12.0) + ajuste fino ±0.05
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(AppI18n.tr("eq_q_factor"), fontSize = 12.sp, color = HiFiColors.TextSecondary)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                .clickable { controller.updateEqBand(selectedBand.copy(q = ((selectedBand.q - 0.05) * 20.0).roundToInt().div(20.0).coerceIn(0.1, 12.0))) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("−", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                        Text(
                            text = String.format("%.2f", selectedBand.q),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = HiFiColors.AccentPcm
                        )
                        Box(
                            modifier = Modifier.clip(CircleShape).background(HiFiColors.SurfaceElevated)
                                .clickable { controller.updateEqBand(selectedBand.copy(q = ((selectedBand.q + 0.05) * 20.0).roundToInt().div(20.0).coerceIn(0.1, 12.0))) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) { Text("+", color = HiFiColors.TextPrimary, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold) }
                    }
                }
                Slider(
                    value = selectedBand.q.toFloat().coerceIn(0.1f, 12.0f),
                    onValueChange = { qVal ->
                        val rounded = (qVal * 20f).roundToInt() / 20.0
                        controller.updateEqBand(selectedBand.copy(q = rounded))
                    },
                    valueRange = 0.1f..12.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = HiFiColors.AccentPcm,
                        activeTrackColor = HiFiColors.AccentPcm,
                        inactiveTrackColor = HiFiColors.SurfaceElevated
                    )
                )
            }
        }
    }
    }
}

@Composable
private fun FrequencyResponseGraph(
    eq: EqState,
    selectedBandIndex: Int,
    isDsdBypassed: Boolean,
    rangeDb: Float = 16f,
    onSelectBand: (Int) -> Unit = {},
    onDragBand: (Int, Double, Double) -> Unit = { _, _, _ -> }
) {
    val curveColor = when {
        isDsdBypassed || !eq.enabled -> HiFiColors.AccentBitPerfect
        else -> HiFiColors.AccentNowPlaying
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(175.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF050508))
                    .pointerInput(eq, rangeDb, selectedBandIndex) {
                        detectDragGestures(
                            onDragStart = { start ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                var best = selectedBandIndex
                                var bestDist = 64f
                                eq.bands.forEachIndexed { idx, b ->
                                    val bx = freqToLogFraction(b.freqHz) * w
                                    val by = h * (1f - ((b.gainDb.toFloat() + rangeDb) / (rangeDb * 2f)).coerceIn(0f, 1f))
                                    val d = kotlin.math.hypot(start.x - bx, start.y - by)
                                    if (d < bestDist) { bestDist = d; best = idx }
                                }
                                onSelectBand(best)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val fx = (change.position.x / w).coerceIn(0f, 1f)
                                val fy = (change.position.y / h).coerceIn(0f, 1f)
                                val nf = logFractionToFreq(fx)
                                val ng = ((1f - fy) * (rangeDb * 2f) - rangeDb).coerceIn(-15f, 15f)
                                onDragBand(selectedBandIndex, nf, (ng * 10f).roundToInt() / 10.0)
                            }
                        )
                    }
            ) {
                val w = size.width
                val h = size.height
                val minDb = -rangeDb
                val maxDb = rangeDb

                fun dbToY(db: Float): Float {
                    val norm = ((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f)
                    return h * (1f - norm)
                }

                // Rejilla horizontal dB (-12, -6, 0, +6, +12)
                for (db in listOf(-12f, -6f, 0f, 6f, 12f)) {
                    val y = dbToY(db)
                    drawLine(
                        color = if (db == 0f) Color(0xFF343746) else Color(0xFF191B24),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = if (db == 0f) 1.5f else 1f
                    )
                }

                // Rejilla vertical logarítmica Hz
                for (hz in listOf(30.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0)) {
                    val x = freqToLogFraction(hz) * w
                    drawLine(
                        color = Color(0xFF191B24),
                        start = Offset(x, 0f),
                        end = Offset(x, h),
                        strokeWidth = 1f
                    )
                }

                // Curva combinada |H(e^jw)| en dB
                val samples = 140
                val linePath = Path()
                val fillPath = Path()
                val zeroY = dbToY(0f)

                for (i in 0..samples) {
                    val frac = i.toFloat() / samples.toFloat()
                    val freq = logFractionToFreq(frac)
                    val magDb = if (isDsdBypassed || !eq.enabled) 0.0 else eq.computeCombinedMagnitudeDb(freq)
                    val x = frac * w
                    val y = dbToY(magDb.toFloat())
                    if (i == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, zeroY)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, zeroY)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(curveColor.copy(alpha = 0.28f), Color.Transparent)
                    )
                )
                drawPath(
                    path = linePath,
                    color = curveColor,
                    style = Stroke(width = 3.2f, cap = StrokeCap.Round)
                )

                // Nodos de cada banda sobre el gráfico
                eq.bands.forEachIndexed { idx, b ->
                    val bx = freqToLogFraction(b.freqHz) * w
                    val by = dbToY(if (!eq.enabled || isDsdBypassed || !b.enabled) 0f else b.gainDb.toFloat())
                    val isSel = idx == selectedBandIndex
                    drawCircle(
                        color = if (isSel) Color.White else curveColor,
                        radius = if (isSel) 9f else 5f,
                        center = Offset(bx, by)
                    )
                    if (isSel) {
                        drawCircle(
                            color = curveColor,
                            radius = 5.5f,
                            center = Offset(bx, by)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("20", "60", "125", "250", "500", "1k", "2k", "5k", "10k", "20k").forEach { lbl ->
                    Text(lbl, fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = HiFiColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun AutoEqHeadphoneFinderCard(
    uiState: PlayerUiState,
    controller: PlayerController
) {
    var query by remember { mutableStateOf(uiState.autoEqQuery) }
    var showImportDialog by remember { mutableStateOf(false) }
    var customName by remember { mutableStateOf("") }
    var customTxt by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        if (uiState.autoEqResults.isEmpty()) {
            controller.searchAutoEq("")
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = HiFiColors.Surface),
        border = BorderStroke(1.dp, HiFiColors.BorderSubtle),
        shape = RoundedCornerShape(4.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Headphones, null, tint = HiFiColors.AccentNowPlaying, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    AppI18n.tr("eq_autoeq_hdr"),
                    color = HiFiColors.AccentNowPlaying,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { showImportDialog = true }) {
                    Text(AppI18n.tr("eq_paste_txt"), color = HiFiColors.TextSecondary, fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                }
            }
            Text(
                AppI18n.tr("eq_autoeq_desc"),
                color = HiFiColors.TextSecondary,
                fontSize = 11.5.sp
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(AppI18n.tr("eq_autoeq_hint"), fontSize = 12.sp) },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = HiFiColors.AccentNowPlaying,
                        unfocusedBorderColor = HiFiColors.BorderStrong,
                        focusedTextColor = HiFiColors.TextPrimary,
                        unfocusedTextColor = HiFiColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { controller.searchAutoEq(query) },
                    colors = ButtonDefaults.buttonColors(containerColor = HiFiColors.AccentNowPlaying),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Icon(Icons.Rounded.Search, "Buscar", tint = HiFiColors.AccentOnFill, modifier = Modifier.size(18.dp))
                }
            }

            if (uiState.isSearchingAutoEq) {
                Text(AppI18n.tr("eq_autoeq_searching"), color = HiFiColors.TextSecondary, fontSize = 11.sp)
            } else {
                uiState.autoEqResults.take(6).forEach { prof ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(HiFiColors.SurfaceElevated)
                            .clickable { controller.applyAutoEqProfile(prof) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prof.name, color = HiFiColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(prof.source, color = HiFiColors.TextSecondary, fontSize = 11.sp)
                        }
                        val (srcLbl, srcCol) = KairoStudio.detectAutoEqSource(prof.source, prof.name)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .border(1.dp, srcCol.copy(alpha = 0.6f), RoundedCornerShape(2.dp))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) { Text(srcLbl, color = srcCol, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 9.sp) }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(HiFiColors.AccentNowPlaying)
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (prof.isOffline) AppI18n.tr("common_apply") else "DB",
                                    color = HiFiColors.AccentOnFill,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            containerColor = HiFiColors.SurfaceElevated,
            title = { Text(AppI18n.tr("eq_import_title"), color = HiFiColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        placeholder = { Text(AppI18n.tr("eq_profile_name_hint"), fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customTxt,
                        onValueChange = { customTxt = it },
                        placeholder = { Text("Preamp: -4.2 dB\nFilter 1: ON LSC Fc 105 Hz Gain 4.0 dB Q 0.71...", fontSize = 11.sp) },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        controller.importAutoEqTxt(customName, customTxt)
                        showImportDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = HiFiColors.AccentNowPlaying,
                        contentColor = HiFiColors.AccentOnFill
                    )
                ) { Text(AppI18n.tr("common_apply"), fontSize = 11.sp) }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(AppI18n.tr("common_cancel"), color = HiFiColors.TextSecondary) }
            }
        )
    }
}
