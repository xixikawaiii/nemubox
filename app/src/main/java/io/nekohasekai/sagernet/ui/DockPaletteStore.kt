package io.nekohasekai.sagernet.ui

import android.content.Context
import java.util.Locale
import kotlin.math.pow

/** UI-only colors. Independent from protocol, node and routing configuration. */
internal object DockPaletteStore {
    private const val PREFS = "nemubox_dock_colors"
    private val roles = arrayOf("fill", "active", "inactive", "glass")
    fun defaultGlass(dark: Boolean) = if (dark) 0xFF132029.toInt() else 0xFFF1FCF6.toInt()
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(dark: Boolean, index: Int) = (if (dark) "dark_" else "light_") + roles[index]

    fun color(palette: NodePresentation.TabPalette, index: Int, dark: Boolean): Int = when (index) {
        0 -> palette.activeFill
        1 -> palette.activeInk
        2 -> palette.inactiveInk
        else -> palette.glassColor ?: defaultGlass(dark)
    }

    fun withColor(palette: NodePresentation.TabPalette, index: Int, value: Int, dark: Boolean): NodePresentation.TabPalette {
        val opaque = value or 0xFF000000.toInt()
        return when (index) {
            0 -> palette.copy(activeFill = opaque)
            1 -> palette.copy(activeInk = opaque)
            2 -> palette.copy(inactiveInk = opaque)
            else -> palette.copy(glassColor = opaque.takeUnless { it == defaultGlass(dark) })
        }
    }

    fun current(ctx: Context, dark: Boolean): NodePresentation.TabPalette {
        val defaults = NodePresentation.tabPalette(dark)
        val stored = prefs(ctx)
        var result = defaults
        for (i in roles.indices) {
            val value = runCatching { stored.getInt(key(dark, i), color(defaults, i, dark)) }.getOrDefault(color(defaults, i, dark))
            result = withColor(result, i, value, dark)
        }
        return result
    }

    fun save(ctx: Context, light: NodePresentation.TabPalette, dark: NodePresentation.TabPalette) {
        prefs(ctx).edit().apply {
            for (night in listOf(false, true)) {
                val palette = if (night) dark else light
                val defaults = NodePresentation.tabPalette(night)
                for (i in roles.indices) {
                    val value = color(palette, i, night) or 0xFF000000.toInt()
                    if (value == color(defaults, i, night)) remove(key(night, i))
                    else putInt(key(night, i), value)
                }
            }
        }.apply()
    }

    fun hex(color: Int): String = String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF)
    fun parseHex(input: String): Int? {
        val value = input.trim().removePrefix("#")
        if (value.length != 6 || value.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
        return value.toIntOrNull(16)?.or(0xFF000000.toInt())
    }

    fun contrast(first: Int, second: Int): Double {
        fun luminance(c: Int): Double {
            fun channel(shift: Int): Double {
                val x = ((c ushr shift) and 255) / 255.0
                return if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        val a = luminance(first)
        val b = luminance(second)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }
}
