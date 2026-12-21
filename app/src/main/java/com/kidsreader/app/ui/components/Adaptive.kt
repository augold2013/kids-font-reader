package com.kidsreader.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kidsreader.app.ui.theme.Motion

/**
 * 当前窗口尺寸（随旋转、分屏、折叠实时更新；Activity 声明了 configChanges，旋转不重建）。
 */
data class WindowSize(val widthDp: Int, val heightDp: Int) {
    /** 横屏（宽大于高）。 */
    val isLandscape: Boolean get() = widthDp > heightDp

    /** 平板级设备：最短边 ≥ 600dp（典型 3:2 平板竖屏 800×1280dp、横屏 1280×800dp）。 */
    val isTablet: Boolean get() = minOf(widthDp, heightDp) >= 600

    /**
     * 是否启用横屏双栏布局：横屏且宽度 ≥ 760dp、高度 ≥ 480dp。
     * 3:2 平板横屏（1280×800dp 或 960×640dp）启用；手机横屏（约 914×411dp）高度不足，仍为单栏并限制内容宽度。
     */
    val isWideLayout: Boolean get() = isLandscape && widthDp >= 760 && heightDp >= 480

    /** 横屏但高度很矮（手机横屏约 411dp），用于压缩纵向留白。 */
    val isCompactHeight: Boolean get() = isLandscape && heightDp < 480
}

@Composable
fun rememberWindowSize(): WindowSize {
    val cfg = LocalConfiguration.current
    return remember(cfg.screenWidthDp, cfg.screenHeightDp) {
        WindowSize(cfg.screenWidthDp, cfg.screenHeightDp)
    }
}

/**
 * 布局模式切换时的柔和淡入：竖屏 ↔ 横屏（或分屏改变宽度）时，新布局从半透明快速淡入到不透明，
 * 配合系统旋转动画，避免生硬跳变；首次进入页面不播放。
 * 需在页面顶层调用一次（在分支之外），再把返回值传给 [layoutFade]。
 */
@Composable
fun rememberLayoutFade(key: Any): Animatable<Float, AnimationVector1D> {
    val alpha = remember { Animatable(1f) }
    var lastKey by remember { mutableStateOf(key) }
    LaunchedEffect(key) {
        if (key != lastKey) {
            lastKey = key
            alpha.snapTo(0.25f)
            alpha.animateTo(1f, tween(Motion.Medium, easing = Motion.EnterEase))
        }
    }
    return alpha
}

/** 把 [rememberLayoutFade] 的透明度应用到布局容器（在 graphicsLayer 中读取，不触发逐帧重组）。 */
fun Modifier.layoutFade(fade: Animatable<Float, AnimationVector1D>): Modifier =
    this.graphicsLayer { alpha = fade.value }

/**
 * 单栏模式下的内容宽度约束：手机横屏 / 平板竖屏时内容居中并限制最大宽度，避免行宽过长；
 * 手机竖屏宽度小于 [maxWidth] 时等同铺满。
 */
@Composable
fun AdaptiveContent(
    maxWidth: Dp = 720.dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .widthIn(max = maxWidth)
                .fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
            content = content,
        )
    }
}
