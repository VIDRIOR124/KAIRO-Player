package com.hifi.dacplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hifi.dacplayer.ui.kairoMaterialSurface
import com.hifi.dacplayer.ui.theme.HiFiColors
import com.hifi.dacplayer.ui.theme.KairoGlassTokens
import com.hifi.dacplayer.ui.theme.KairoHapticTokens
import com.hifi.dacplayer.ui.theme.KairoIconView
import com.hifi.dacplayer.ui.theme.KairoIcons
import com.hifi.dacplayer.ui.theme.KairoMotionTokens
import com.hifi.dacplayer.ui.theme.KairoRadii
import com.hifi.dacplayer.ui.theme.KairoUiFont
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Contenedor reutilizable de personalización contextual por pulsación larga (~380 ms).
 * - No intercepta toques de botones hijos que consuman el evento.
 * - Escala suave a 0.96f con KairoMotionTokens.Snappy mientras se mantiene presionado.
 * - Al activarse: háptico diferenciado y overlay flotante ligero (sin blur GPU pesado).
 */
@Composable
fun CustomizableSection(
    sectionTitle: String,
    sectionSubtitle: String,
    onClick: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    var isHolding by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    val pressScale by animateFloatAsState(
        targetValue = if (isHolding) KairoMotionTokens.LongPressScale else 1f,
        animationSpec = KairoMotionTokens.snappyFloat(),
        label = "customizableSectionScale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .pointerInput(onClick) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    isHolding = true
                    val upBeforeTimeout = withTimeoutOrNull(KairoMotionTokens.LongPressTriggerMs) {
                        waitForUpOrCancellation()
                    }
                    isHolding = false
                    if (upBeforeTimeout == null) {
                        // Alcanzó los 380 ms -> abrir menú contextual de personalización
                        KairoHapticTokens.longPress(view)
                        menuOpen = true
                        waitForUpOrCancellation()
                    } else if (!upBeforeTimeout.isConsumed) {
                        val moved = (upBeforeTimeout.position - down.position).getDistance()
                        if (moved < viewConfiguration.touchSlop) {
                            onClick()
                        }
                    }
                }
            }
    ) {
        content()
    }

    if (menuOpen) {
        val effectiveGlass = KairoGlassTokens.rememberEffectiveGlassLevel()
        val glassSpec = KairoGlassTokens.specFor(effectiveGlass)
        val sheetShape = RoundedCornerShape(KairoRadii.Container)

        Dialog(
            onDismissRequest = { menuOpen = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HiFiColors.Background.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { menuOpen = false }
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(KairoMotionTokens.FadeIn) + scaleIn(
                        initialScale = 0.94f,
                        animationSpec = KairoMotionTokens.expressiveFloat()
                    ),
                    exit = fadeOut(KairoMotionTokens.FadeOut) + scaleOut(
                        targetScale = 0.96f,
                        animationSpec = KairoMotionTokens.snappyFloat()
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .kairoMaterialSurface(
                                shape = sheetShape,
                                baseColor = HiFiColors.SurfaceContainerHigh,
                                accentTint = HiFiColors.AccentNowPlaying,
                                elevated = true,
                                borderColor = HiFiColors.BorderStrong.copy(alpha = glassSpec.specularAlpha.coerceAtLeast(0.24f)),
                                useLiveBackdropBlur = false
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(KairoRadii.Control))
                                    .background(HiFiColors.SecondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                KairoIconView(
                                    icon = KairoIcons.Customize,
                                    tint = HiFiColors.TextOnSecondaryContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sectionTitle,
                                    color = HiFiColors.TextPrimary,
                                    fontFamily = KairoUiFont,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = sectionSubtitle,
                                    color = HiFiColors.TextSecondary,
                                    fontFamily = KairoUiFont,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(HiFiColors.SurfaceContainer)
                                    .clickable {
                                        KairoHapticTokens.tick(view)
                                        menuOpen = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                KairoIconView(
                                    icon = KairoIcons.Close,
                                    tint = HiFiColors.TextPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        menuContent { menuOpen = false }

                        // Footer reset action
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(KairoRadii.Control))
                                .background(HiFiColors.SurfaceContainer)
                                .border(
                                    width = glassSpec.borderWidthDp,
                                    color = HiFiColors.BorderSubtle,
                                    shape = RoundedCornerShape(KairoRadii.Control)
                                )
                                .clickable {
                                    KairoHapticTokens.confirm(view)
                                    onReset()
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            KairoIconView(
                                icon = KairoIcons.Reset,
                                tint = HiFiColors.TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Restablecer sección",
                                color = HiFiColors.TextPrimary,
                                fontFamily = KairoUiFont,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
