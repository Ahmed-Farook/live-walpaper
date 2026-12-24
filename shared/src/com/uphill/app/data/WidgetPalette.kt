package com.uphill.app.data

import java.time.LocalTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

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
            Scene.OCEAN -> WidgetPalette(0x0A2836, 0xE9F6F5, 0x7FD0CF)
            Scene.CITY -> WidgetPalette(0x231B33, 0xF5EDF3, 0xFFB48C)
            Scene.AUTUMN -> WidgetPalette(0x32150B, 0xFFF0DA, 0xFFB93F)
        }

        /** The mountain's. */
        val LAMP = WidgetPalette(0x140C07, 0xF7EEE1, 0xF2A33A)

        /**
         * The colours for the light the scene has at [hour], fading over the same hours as SceneRenderer's. Only into
         * and out of the day is there a step, half way: from dark to light, text would be lost in between.
         */
        fun at(hour: Float): WidgetPalette = when {
            hour < 4.5f -> NIGHT.palette
            hour < 6.5f -> mix(NIGHT.palette, DAWN.palette, (hour - 4.5f) / 2f)
            hour < 7.75f -> DAWN.palette
            hour < 17.25f -> DAY.palette
            hour < 18.5f -> DUSK.palette
            hour < 20.5f -> mix(DUSK.palette, NIGHT.palette, (hour - 18.5f) / 2f)
            else -> NIGHT.palette
        }

        private fun mix(a: WidgetPalette, b: WidgetPalette, t: Float): WidgetPalette {
            fun mix(x: Int, y: Int) = listOf(16, 8, 0).sumOf { s ->
                val from = (x shr s) and 0xFF
                (from + (((y shr s) and 0xFF) - from) * t).roundToInt() shl s
            }
            return WidgetPalette(mix(a.background, b.background), mix(a.text, b.text), mix(a.circle, b.circle))
        }
    }
}

/** The widget changes colour at most this often: a day has 96 quarters of an hour. */
const val QUARTERS = 96
fun quarterNow(): Int = LocalTime.now().toSecondOfDay() / 900

/** What the widget wears in one [quarter] of an hour of the day. */
fun Settings.widgetPalette(quarter: Int): WidgetPalette = when (widgetTheme) {
    WidgetTheme.AUTO -> if (light == LightMode.LAMP) WidgetTheme.lamp(scene) else WidgetTheme.at((quarter + 0.5f) / 4f)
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
