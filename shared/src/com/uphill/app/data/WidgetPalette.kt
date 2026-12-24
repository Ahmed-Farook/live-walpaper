package com.uphill.app.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** The widget's three colours, as RRGGBB. Everything else in it is mixed from these. */
data class WidgetPalette(val background: Int, val text: Int, val circle: Int)

/** The widget in the light of the wallpaper: always one time of day, whichever it is now, or the user's own colours. */
enum class WidgetTheme(val label: String, val hour: Float) {
    AUTO("Auto", 0f),
    DAWN("Dawn", 6.5f),
    DAY("Day", 12f),
    DUSK("Dusk", 18.5f),
    NIGHT("Night", 0f),
    CUSTOM("Custom", 0f);

    val palette: WidgetPalette
        get() = when (this) {
            DAWN -> WidgetPalette(0x3B2238, 0xFFEDE4, 0xFFA98F)
            DAY -> WidgetPalette(0xFFF4DC, 0x2A1608, 0xA8570F)
            DUSK -> WidgetPalette(0x3A1209, 0xFFE9D2, 0xFF9A52)
            NIGHT -> WidgetPalette(0x141B33, 0xE8EEFB, 0x9DB5E8)
            AUTO, CUSTOM -> LAMP
        }

    companion object {
        /** For the lamp, which shines the same all day but in each scene's own colours. */
        fun lamp(scene: Scene): WidgetPalette = when (scene) {
            Scene.MOUNTAIN -> LAMP
            Scene.SNOW -> WidgetPalette(0x17243A, 0xEEF4FC, 0xA9C8F0)
            Scene.DESERT -> WidgetPalette(0x35120C, 0xFFEBD6, 0xFFA35C)
            Scene.FOREST -> WidgetPalette(0x10231A, 0xEDF5E6, 0xB4D46A)
        }

        /** The mountain's. */
        val LAMP = WidgetPalette(0x140C07, 0xF7EEE1, 0xF2A33A)

        /** The time of day the scene shows at [hour]. */
        fun at(hour: Int): WidgetTheme = when (hour) {
            in 5..7 -> DAWN
            in 8..16 -> DAY
            in 17..19 -> DUSK
            else -> NIGHT
        }
    }
}

/** What the widget wears at [hour] of the day. */
fun Settings.widgetPalette(hour: Int): WidgetPalette = when (widgetTheme) {
    WidgetTheme.AUTO -> if (light == LightMode.LAMP) WidgetTheme.lamp(scene) else WidgetTheme.at(hour).palette
    WidgetTheme.CUSTOM -> widgetCustom
    else -> widgetTheme.palette
}

/** Readable text and circles for a background alone, which is all that could be chosen before 1.8. */
internal fun paletteFor(background: Int): WidgetPalette =
    if (luminance(background) < 0.4f) WidgetPalette(background, 0xF7EEE1, 0xF2A33A) else WidgetPalette(background, 0x17100B, 0x9A5200)

/** WCAG contrast between two colours: 1 is none, 21 is black on white. */
fun contrast(a: Int, b: Int): Float {
    val x = luminance(a)
    val y = luminance(b)
    return (max(x, y) + 0.05f) / (min(x, y) + 0.05f)
}

private fun luminance(rgb: Int): Float {
    fun channel(shift: Int): Float {
        val v = ((rgb shr shift) and 0xFF) / 255f
        return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }
    return 0.2126f * channel(16) + 0.7152f * channel(8) + 0.0722f * channel(0)
}
