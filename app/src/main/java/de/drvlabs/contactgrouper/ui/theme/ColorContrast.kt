package de.drvlabs.contactgrouper.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt
import kotlin.math.pow

const val MinimumReadableContrastRatio = 4.5

// Keep the saved hue and use the same opaque fill on every surface, including in dark mode.
fun visibleGroupColor(groupColor: Color): Color {
    val (hue, saturation) = groupColor.toHsl()
    if (saturation <= 0.1f) return groupColor.copy(alpha = 1f)
    return vibrantGroupColor(hue, saturation)
}

internal fun Color.toHsl(): FloatArray {
    val hsl = FloatArray(3)
    ColorUtils.RGBToHSL(
        (red * 255).roundToInt(),
        (green * 255).roundToInt(),
        (blue * 255).roundToInt(),
        hsl
    )
    return hsl
}

internal fun vibrantGroupColor(hue: Float, saturation: Float): Color {
    val lightness = if (hue in 25f..65f) 0.58f else 0.46f
    return Color.hsl(hue, saturation.coerceIn(0.7f, 0.95f), lightness)
}

fun readableContentColorFor(background: Color): Color {
    val blackContrast = contrastRatio(Color.Black, background)
    val whiteContrast = contrastRatio(Color.White, background)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

fun contrastRatio(foreground: Color, background: Color): Double {
    val foregroundLuminance = relativeLuminance(foreground)
    val backgroundLuminance = relativeLuminance(background)
    val lighter = maxOf(foregroundLuminance, backgroundLuminance)
    val darker = minOf(foregroundLuminance, backgroundLuminance)
    return (lighter + 0.05) / (darker + 0.05)
}

fun relativeLuminance(color: Color): Double {
    val red = color.red.toLinearSrgb()
    val green = color.green.toLinearSrgb()
    val blue = color.blue.toLinearSrgb()
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue
}

private fun Float.toLinearSrgb(): Double {
    val channel = coerceIn(0f, 1f).toDouble()
    return if (channel <= 0.04045) {
        channel / 12.92
    } else {
        ((channel + 0.055) / 1.055).pow(2.4)
    }
}
