package com.kidsreader.app.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 全 App 统一的动效参数：克制、轻快、有回弹感但不夸张，
 * 与原有米白/森林绿的柔和风格保持一致。
 */
object Motion {
    /** 小控件状态变化：按压、选中、提示淡入。 */
    const val Fast = 160

    /** 页面内展开/收起、内容切换。 */
    const val Medium = 280

    /** 整页转场。 */
    const val Slow = 360

    val StandardEase = FastOutSlowInEasing

    /** 进入动画的缓出曲线（快起慢停）。 */
    val EnterEase = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** 退出动画的缓入曲线（慢起快走）。 */
    val ExitEase = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

    /** 按压缩放的弹簧参数。 */
    val PressSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessMediumLow * 2,
    )
}
