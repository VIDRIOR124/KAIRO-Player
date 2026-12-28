package com.hifi.dacplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoHapticTokens
import com.hifi.dacplayer.ui.theme.KairoIconView
import com.hifi.dacplayer.ui.theme.KairoIcons
import com.hifi.dacplayer.ui.theme.KairoMonoFont
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoSemanticIcon
import com.hifi.dacplayer.ui.theme.KairoUiFont
import com.hifi.dacplayer.ui.theme.MiniPlayerSectionConfig

/**
 * Chips técnicos modulares (FLAC / 24-bit / kHz / DAC) con números tabulares
 * y forma/ícono redundante junto al color para accesibilidad WCAG 1.4.1.
 */
@Composable
fun MiniPlayerTechChipsRow(
    cfg: MiniPlayerSectionConfig,
    formatText: String?,
    bitDepthText: String?,
    sampleRateText: String?,
    dacLabel: String?,
    isDsd: Boolean,
    isBitPerfect: Boolean,
    modifier: Modifier = Modifier
) {
    val chips = buildList {
        if (cfg.showChipFormat && !formatText.isNullOrBlank()) {
            add(Triple(KairoIcons.Codec, formatText, if (isDsd) HiFiColors.AccentDsd else HiFiColors.BadgeSq))
        }
        if (cfg.showChipBitDepth && !bitDepthText.isNullOrBlank()) {
            add(Triple(KairoIcons.BitDepth, bitDepthText, if (isDsd) HiFiColors.AccentDsd else HiFiColors.BadgeHr))
        }
        if (cfg.showChipSampleRate && !sampleRateText.isNullOrBlank()) {
            add(Triple(KairoIcons.SampleRate, sampleRateText, if (isDsd) HiFiColors.AccentDsd else HiFiColors.AccentPcm))
        }
        if (cfg.showChipDac && !dacLabel.isNullOrBlank()) {
            add(Triple(KairoIcons.Dac, dacLabel, if (isBitPerfect) HiFiColors.AccentBitPerfect else HiFiColors.TextSecondary))
        }
    }
    if (chips.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        chips.forEach { (icon, text, color) ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(KairoRadii.Control))
                    .background(color.copy(alpha = 0.14f))
                    .border(0.75.dp, color.copy(alpha = 0.36f), RoundedCornerShape(KairoRadii.Control))
                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                KairoIconView(icon = icon, tint = color, modifier = Modifier.size(11.dp))
                Text(
                    text = text,
                    color = color,
                    fontFamily = KairoMonoFont,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Menú visual flotante del Mini-Player con mini-vistas previas reales,
 * chips técnicos modulares y controles rápidos.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MiniPlayerCustomizerMenu(
    cfg: MiniPlayerSectionConfig,
    onUpdate: ((MiniPlayerSectionConfig) -> MiniPlayerSectionConfig) -> Unit
) {
    val view = LocalView.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "DISPOSICIÓN DEL MINI-PLAYER",
            color = HiFiColors.TextMuted,
            fontFamily = KairoMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniPreviewOptionCard(
                id = "compact",
                label = "Compacto",
                selected = cfg.layoutStyle == "compact",
                showChips = false,
                showSeekbar = false,
                modifier = Modifier.weight(1f)
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(layoutStyle = "compact") }
            }
            MiniPreviewOptionCard(
                id = "studio",
                label = "Estudio",
                selected = cfg.layoutStyle == "studio",
                showChips = false,
                showSeekbar = true,
                modifier = Modifier.weight(1f)
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(layoutStyle = "studio") }
            }
            MiniPreviewOptionCard(
                id = "telemetry",
                label = "Telemetría",
                selected = cfg.layoutStyle == "telemetry",
                showChips = true,
                showSeekbar = true,
                modifier = Modifier.weight(1f)
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(layoutStyle = "telemetry") }
            }
        }

        Text(
            text = "CHIPS TÉCNICOS MODULARES",
            color = HiFiColors.TextMuted,
            fontFamily = KairoMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniToggleChip(
                icon = KairoIcons.Codec,
                label = "FLAC / DSD",
                active = cfg.showChipFormat
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showChipFormat = !it.showChipFormat) }
            }
            MiniToggleChip(
                icon = KairoIcons.BitDepth,
                label = "24-bit",
                active = cfg.showChipBitDepth
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showChipBitDepth = !it.showChipBitDepth) }
            }
            MiniToggleChip(
                icon = KairoIcons.SampleRate,
                label = "kHz",
                active = cfg.showChipSampleRate
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showChipSampleRate = !it.showChipSampleRate) }
            }
            MiniToggleChip(
                icon = KairoIcons.Dac,
                label = "DAC",
                active = cfg.showChipDac
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showChipDac = !it.showChipDac) }
            }
        }

        Text(
            text = "CONTROLES RÁPIDOS",
            color = HiFiColors.TextMuted,
            fontFamily = KairoMonoFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            style = TextStyle(fontFeatureSettings = "tnum")
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MiniToggleChip(
                icon = KairoIcons.SkipNext,
                label = "Ant / Sig",
                active = cfg.showPrevNext
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showPrevNext = !it.showPrevNext) }
            }
            MiniToggleChip(
                icon = KairoIcons.Seekbar,
                label = "Progreso",
                active = cfg.showSeekbar
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showSeekbar = !it.showSeekbar) }
            }
            MiniToggleChip(
                icon = KairoIcons.Queue,
                label = "Cola",
                active = cfg.showQueue
            ) {
                KairoHapticTokens.tick(view)
                onUpdate { it.copy(showQueue = !it.showQueue) }
            }
        }
    }
}

@Composable
private fun MiniPreviewOptionCard(
    id: String,
    label: String,
    selected: Boolean,
    showChips: Boolean,
    showSeekbar: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit
) {
    val accent = HiFiColors.AccentNowPlaying
    val shape = RoundedCornerShape(KairoRadii.Control)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) HiFiColors.SecondaryContainer else HiFiColors.SurfaceContainer)
            .border(
                width = if (selected) 1.5.dp else 0.75.dp,
                color = if (selected) accent else HiFiColors.BorderSubtle,
                shape = shape
            )
            .clickable { onSelect() }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Silueta visual real del Mini-Player
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(HiFiColors.Background)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (id == "compact") 18.dp else 14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent.copy(alpha = 0.45f))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.82f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(HiFiColors.TextPrimary.copy(alpha = 0.8f))
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.55f)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(HiFiColors.TextMuted.copy(alpha = 0.7f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(width = 12.dp, height = 10.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent)
                )
            }
            if (showChips) {
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(width = 14.dp, height = 4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(HiFiColors.AccentPcm.copy(alpha = 0.75f))
                        )
                    }
                }
            }
            if (showSeekbar) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(HiFiColors.SurfaceContainerHigh)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.58f)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (selected) {
                KairoIconView(
                    icon = KairoIcons.Check,
                    tint = accent,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                color = if (selected) HiFiColors.TextOnSecondaryContainer else HiFiColors.TextSecondary,
                fontFamily = KairoUiFont,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MiniToggleChip(
    icon: KairoSemanticIcon,
    label: String,
    active: Boolean,
    onToggle: () -> Unit
) {
    val accent = HiFiColors.AccentNowPlaying
    val shape = RoundedCornerShape(KairoRadii.Control)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (active) accent.copy(alpha = 0.18f) else HiFiColors.SurfaceContainer)
            .border(
                width = 0.75.dp,
                color = if (active) accent.copy(alpha = 0.55f) else HiFiColors.BorderSubtle,
                shape = shape
            )
            .clickable { onToggle() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        KairoIconView(
            icon = icon,
            tint = if (active) accent else HiFiColors.TextMuted,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            color = if (active) HiFiColors.TextPrimary else HiFiColors.TextSecondary,
            fontFamily = KairoUiFont,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}
