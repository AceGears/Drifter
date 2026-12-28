package com.acegears.drifter.core.designsystem

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** The twelve built-in themes. [storageKey] is what gets persisted; never rename one. */
enum class ThemeId(val storageKey: String, val displayName: String, val tagline: String) {
    SIGNATURE("signature", "Drifter Signature", "Charcoal with metallic accents"),
    MIDNIGHT_AMOLED("midnight_amoled", "Midnight AMOLED", "True black surfaces"),
    PURE_LIGHT("pure_light", "Pure Light", "Clean light styling"),
    OBSIDIAN("obsidian", "Obsidian", "Dark glass and polished metal"),
    CYBERNETIC("cybernetic", "Cybernetic", "Digital styling, controlled neon"),
    AURORA("aurora", "Aurora", "Flowing atmospheric colour"),
    CRIMSON("crimson", "Crimson", "Deep red and black"),
    OCEANIC("oceanic", "Oceanic", "Immersive blue"),
    EMBER("ember", "Ember", "Warm firelight"),
    CELESTIAL("celestial", "Celestial", "Cosmic light"),
    RETRO_VINYL("retro_vinyl", "Retro Vinyl", "Vintage record player"),
    ADAPTIVE_ARTWORK("adaptive_artwork", "Adaptive Artwork", "Follows the current artwork"),
    ;

    companion object {
        fun fromKey(key: String?): ThemeId = entries.firstOrNull { it.storageKey == key } ?: SIGNATURE
    }
}

/** Background ambience a theme asks for. Rendering arrives with the ambience phase. */
enum class Ambience { NONE, EMBERS, STARS, AURORA, WATER, SCANLINES, VINYL_GRAIN }

/** How a theme moves. [durationScale] multiplies every standard animation duration. */
enum class MotionProfile(val durationScale: Float) { CRISP(0.8f), STANDARD(1f), FLUID(1.25f) }

/**
 * Everything that makes one theme look and move the way it does. The Material colour scheme
 * is derived from these few roles so that every theme stays internally consistent.
 */
data class ThemeSpec(
    val id: ThemeId,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceRaised: Color,
    val outline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSecondary: Color,
    val danger: Color,
    val cornerRadiusDp: Int,
    val motion: MotionProfile,
    val ambience: Ambience,
) {
    fun toColorScheme(): ColorScheme {
        val container = lerp(surfaceRaised, accent, 0.24f)
        val highest = lerp(surfaceRaised, textPrimary, 0.06f)
        val onDanger = if (isDark) Color(0xFF2A0508) else Color(0xFFFFFFFF)
        val base = if (isDark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = accent,
            onPrimary = onAccent,
            primaryContainer = container,
            onPrimaryContainer = textPrimary,
            inversePrimary = lerp(accent, background, 0.4f),
            secondary = accentSecondary,
            onSecondary = background,
            secondaryContainer = container,
            onSecondaryContainer = textPrimary,
            tertiary = accentSecondary,
            onTertiary = background,
            tertiaryContainer = lerp(surfaceRaised, accentSecondary, 0.24f),
            onTertiaryContainer = textPrimary,
            background = background,
            onBackground = textPrimary,
            surface = surface,
            onSurface = textPrimary,
            surfaceVariant = surfaceRaised,
            onSurfaceVariant = textSecondary,
            surfaceTint = accent,
            inverseSurface = textPrimary,
            inverseOnSurface = background,
            error = danger,
            onError = onDanger,
            errorContainer = lerp(surfaceRaised, danger, 0.3f),
            onErrorContainer = textPrimary,
            outline = outline,
            outlineVariant = lerp(outline, surface, 0.5f),
            scrim = Color(0xFF000000),
            surfaceBright = highest,
            surfaceDim = background,
            surfaceContainerLowest = background,
            surfaceContainerLow = surface,
            surfaceContainer = lerp(surface, surfaceRaised, 0.5f),
            surfaceContainerHigh = surfaceRaised,
            surfaceContainerHighest = highest,
        )
    }
}
