package com.kidsreader.app.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kidsreader.app.core.tts.TtsPlaybackState
import com.kidsreader.app.core.tts.TtsPlayer
import com.kidsreader.app.ui.components.rememberPressScale
import com.kidsreader.app.ui.theme.Motion
import com.kidsreader.app.ui.theme.ReadingPalette
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 阅读页底部紧凑朗读控制条：
 * 播放/暂停（暂停后变为继续）、停止、语速滑条（0.5×~2.0×，松手提交并写入偏好）、
 * 可展开的音调滑条（0.5~2.0），以及引擎缺失/语音数据缺失时的友好提示。
 * 状态切换（暂停↔播放、音调面板展开、错误提示出现）均带过渡动画。
 */
@Composable
fun TtsControlBar(
    state: TtsPlaybackState,
    rate: Float,
    pitch: Float,
    errorMessage: String?,
    enabled: Boolean,
    palette: ReadingPalette,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
    onRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
    navigationBarPadding: Boolean = true,
    compact: Boolean = false,
) {
    var rateDraft by remember { mutableFloatStateOf(rate) }
    var pitchDraft by remember { mutableFloatStateOf(pitch) }
    var showPitch by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(rate) { rateDraft = rate }
    LaunchedEffect(pitch) { pitchDraft = pitch }
    LaunchedEffect(errorMessage) { if (errorMessage != null) lastError = errorMessage }

    val playPauseLabel = when (state) {
        TtsPlaybackState.PLAYING -> "暂停"
        TtsPlaybackState.PAUSED -> "继续"
        TtsPlaybackState.IDLE -> "播放"
    }
    val stopEnabled = state != TtsPlaybackState.IDLE

    val playInteraction = remember { MutableInteractionSource() }
    val playScale = rememberPressScale(playInteraction, pressedScale = 0.9f)
    val playBg by animateColorAsState(
        targetValue = if (enabled) palette.button else palette.button.copy(alpha = 0.4f),
        animationSpec = tween(Motion.Fast),
        label = "playBg",
    )

    val stopInteraction = remember { MutableInteractionSource() }
    val stopScale = rememberPressScale(stopInteraction, pressedScale = 0.9f)
    val stopGlyphColor by animateColorAsState(
        targetValue = if (stopEnabled) palette.text else palette.muted.copy(alpha = 0.6f),
        animationSpec = tween(Motion.Fast),
        label = "stopGlyph",
    )
    val stopBorderColor by animateColorAsState(
        targetValue = if (stopEnabled) palette.cardBorder else palette.cardBorder.copy(alpha = 0.45f),
        animationSpec = tween(Motion.Fast),
        label = "stopBorder",
    )

    val pitchInteraction = remember { MutableInteractionSource() }
    val pitchScale = rememberPressScale(pitchInteraction, pressedScale = 0.93f)
    val pitchBg by animateColorAsState(
        targetValue = if (showPitch) palette.accentSoft else palette.chip,
        animationSpec = tween(Motion.Fast),
        label = "pitchChipBg",
    )
    val pitchBorder by animateColorAsState(
        targetValue = if (showPitch) palette.annotation else palette.cardBorder,
        animationSpec = tween(Motion.Fast),
        label = "pitchChipBorder",
    )
    val pitchFg by animateColorAsState(
        targetValue = if (showPitch) palette.onAccentSoft else palette.text,
        animationSpec = tween(Motion.Fast),
        label = "pitchChipFg",
    )

    // 播放中：按钮外圈一圈柔和的呼吸光环
    val playing = state == TtsPlaybackState.PLAYING
    val haloAlpha by if (playing) {
        val transition = rememberInfiniteTransition(label = "ttsHalo")
        transition.animateFloat(
            initialValue = 0.10f,
            targetValue = 0.32f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1100),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "haloAlpha",
        )
    } else {
        remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    }

    Surface(
        color = palette.card,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (navigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
                .padding(
                    start = 14.dp,
                    end = 14.dp,
                    top = if (compact) 6.dp else 10.dp,
                    bottom = if (compact) 4.dp else 6.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 播放 / 暂停 / 继续
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    Canvas(modifier = Modifier.size(48.dp)) {
                        if (haloAlpha > 0f) {
                            drawCircle(color = palette.button.copy(alpha = haloAlpha))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .semantics { contentDescription = playPauseLabel }
                            .graphicsLayer {
                                scaleX = playScale
                                scaleY = playScale
                            }
                            .clip(CircleShape)
                            .background(playBg)
                            .clickable(
                                interactionSource = playInteraction,
                                indication = LocalIndication.current,
                                enabled = enabled,
                            ) {
                                when (state) {
                                    TtsPlaybackState.PLAYING -> onPause()
                                    TtsPlaybackState.PAUSED -> onResume()
                                    TtsPlaybackState.IDLE -> onPlay()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        AnimatedContent(
                            targetState = playing,
                            transitionSpec = {
                                (fadeIn(tween(Motion.Fast)) + scaleIn(tween(Motion.Fast), initialScale = 0.7f)) togetherWith
                                    (fadeOut(tween(Motion.Fast)) + scaleOut(tween(Motion.Fast), targetScale = 0.7f))
                            },
                            label = "playPauseGlyph",
                        ) { isPlaying ->
                            PlayPauseGlyph(showPause = isPlaying, color = palette.onButton)
                        }
                    }
                }

                // 停止
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "停止" }
                        .graphicsLayer {
                            scaleX = stopScale
                            scaleY = stopScale
                        }
                        .clip(CircleShape)
                        .border(1.dp, stopBorderColor, CircleShape)
                        .clickable(
                            interactionSource = stopInteraction,
                            indication = LocalIndication.current,
                            enabled = stopEnabled,
                        ) { onStop() },
                    contentAlignment = Alignment.Center,
                ) {
                    StopGlyph(color = stopGlyphColor)
                }

                // 语速
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("语速", fontSize = 12.sp, color = palette.muted)
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatRate(rateDraft) + "×",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.text,
                        )
                    }
                    CompactSlider(
                        value = rateDraft,
                        palette = palette,
                        enabled = enabled,
                        onValueChange = { rateDraft = it },
                        onCommit = {
                            val v = (rateDraft * 10f).roundToInt() / 10f
                            rateDraft = v.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
                            onRateChange(rateDraft)
                        },
                    )
                }

                // 音调展开按钮
                Box(
                    modifier = Modifier
                        .semantics { contentDescription = "音调设置" }
                        .graphicsLayer {
                            scaleX = pitchScale
                            scaleY = pitchScale
                        }
                        .clip(RoundedCornerShape(50))
                        .background(pitchBg)
                        .border(1.dp, pitchBorder, RoundedCornerShape(50))
                        .clickable(
                            interactionSource = pitchInteraction,
                            indication = LocalIndication.current,
                        ) { showPitch = !showPitch }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "音调",
                            fontSize = 12.sp,
                            color = pitchFg,
                        )
                        val chevronRotation by animateFloatAsState(
                            targetValue = if (showPitch) 180f else 0f,
                            animationSpec = tween(Motion.Medium),
                            label = "pitchChevron",
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "▾",
                            fontSize = 10.sp,
                            color = pitchFg,
                            modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showPitch,
                enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.EnterEase)),
                exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium, easing = Motion.ExitEase)),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("音调", fontSize = 12.sp, color = palette.muted)
                    Spacer(Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        CompactSlider(
                            value = pitchDraft,
                            palette = palette,
                            enabled = enabled,
                            onValueChange = { pitchDraft = it },
                            onCommit = {
                                val v = (pitchDraft * 10f).roundToInt() / 10f
                                pitchDraft = v.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE)
                                onPitchChange(pitchDraft)
                            },
                        )
                    }
                    Text(formatRate(pitchDraft), fontSize = 12.sp, color = palette.text)
                }
            }

            AnimatedVisibility(
                visible = errorMessage != null,
                enter = fadeIn(tween(Motion.Medium)) + expandVertically(tween(Motion.Medium, easing = Motion.EnterEase)),
                exit = fadeOut(tween(Motion.Fast)) + shrinkVertically(tween(Motion.Medium, easing = Motion.ExitEase)),
            ) {
                val msg = errorMessage ?: lastError ?: ""
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.errorSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = msg,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = palette.onErrorSoft,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "知道了",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.onErrorSoft,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onDismissError)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactSlider(
    value: Float,
    palette: ReadingPalette,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onCommit: () -> Unit,
) {
    Slider(
        value = value.coerceIn(TtsPlayer.MIN_RATE, TtsPlayer.MAX_RATE),
        onValueChange = onValueChange,
        onValueChangeFinished = onCommit,
        enabled = enabled,
        valueRange = TtsPlayer.MIN_RATE..TtsPlayer.MAX_RATE,
        steps = 14,
        modifier = Modifier.height(30.dp),
        colors = SliderDefaults.colors(
            thumbColor = palette.button,
            activeTrackColor = palette.button,
            inactiveTrackColor = palette.cardBorder,
            activeTickColor = palette.onButton.copy(alpha = 0.35f),
            inactiveTickColor = palette.muted.copy(alpha = 0.35f),
        ),
    )
}

@Composable
private fun PlayPauseGlyph(showPause: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        if (showPause) {
            val barW = size.width * 0.28f
            val barH = size.height * 0.92f
            val top = (size.height - barH) / 2f
            drawRoundRect(color, Offset(size.width * 0.12f, top), Size(barW, barH), CornerRadius(2.5f, 2.5f))
            drawRoundRect(color, Offset(size.width * 0.60f, top), Size(barW, barH), CornerRadius(2.5f, 2.5f))
        } else {
            val path = Path().apply {
                moveTo(size.width * 0.18f, size.height * 0.06f)
                lineTo(size.width * 0.90f, size.height * 0.5f)
                lineTo(size.width * 0.18f, size.height * 0.94f)
                close()
            }
            drawPath(path, color)
        }
    }
}

@Composable
private fun StopGlyph(color: Color) {
    Canvas(modifier = Modifier.size(12.dp)) {
        drawRoundRect(color, Offset.Zero, size, CornerRadius(2f, 2f))
    }
}

private fun formatRate(v: Float): String = String.format(Locale.US, "%.1f", v)
