package com.acegears.drifter.core.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.acegears.drifter.core.common.TextSize

/** The active theme, for the few places that need more than the Material colour scheme. */
val LocalThemeSpec = staticCompositionLocalOf { ThemeCatalog.spec(ThemeId.SIGNATURE) }

/**
 * Motion settings every animated component must consult. [enabled] false means no animation
 * at all; [reduced] means keep fades but drop movement and scale.
 */
data class MotionSettings(val enabled: Boolean = true, val reduced: Boolean = false, val durationScale: Float = 1f) {
    /** Scales a standard duration; 0 when animations are switched off. */
    fun duration(standardMs: Int): Int = if (enabled) (standardMs * durationScale).toInt() else 0
}

val LocalMotion = staticCompositionLocalOf { MotionSettings() }

/** Fixed spacing steps. Screens use these instead of ad-hoc dp values. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** Smallest touch target allowed anywhere. */
    val touchTarget = 48.dp
}

private fun shapesFor(radiusDp: Int): Shapes = Shapes(
    extraSmall = RoundedCornerShape((radiusDp * 0.3f).dp),
    small = RoundedCornerShape((radiusDp * 0.55f).dp),
    medium = RoundedCornerShape(radiusDp.dp),
    large = RoundedCornerShape((radiusDp * 1.4f).dp),
    extraLarge = RoundedCornerShape((radiusDp * 2f).dp),
)

private val drifterTypography: Typography = Typography().let { base ->
    base.copy(
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.1).sp),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Medium),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelSmall = base.labelSmall.copy(letterSpacing = 0.4.sp),
    )
}

@Composable
fun DrifterTheme(
    spec: ThemeSpec,
    animationsEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    textSize: Float = TextSize.DEFAULT,
    content: @Composable () -> Unit,
) {
    val colors = remember(spec) { spec.toColorScheme() }
    val shapes = remember(spec.cornerRadiusDp) { shapesFor(spec.cornerRadiusDp) }
    val motion = remember(spec.motion, animationsEnabled, reducedMotion) {
        MotionSettings(enabled = animationsEnabled, reduced = reducedMotion, durationScale = spec.motion.durationScale)
    }
    // Drifter's own text size is laid on the phone's here, once, for everything drawn inside
    // the theme (dialogs and sheets included): every size given in sp follows.
    val phone = LocalDensity.current
    val density = remember(phone.density, phone.fontScale, textSize) { Density(phone.density, TextSize.applied(phone.fontScale, textSize)) }
    CompositionLocalProvider(LocalThemeSpec provides spec, LocalMotion provides motion, LocalDensity provides density) {
        MaterialTheme(colorScheme = colors, shapes = shapes, typography = drifterTypography, content = content)
    }
}
