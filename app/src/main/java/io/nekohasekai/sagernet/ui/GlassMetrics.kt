package io.nekohasekai.sagernet.ui

import kotlin.math.max
import kotlin.math.min

/** Pure geometry shared by the preview and the full-screen wallpaper decoder. */
internal data class WallpaperCrop(
    val width: Int, val height: Int, val left: Int, val top: Int, val right: Int, val bottom: Int
)

internal fun wallpaperCrop(iw: Int, ih: Int, w: Int, h: Int): WallpaperCrop {
    require(minOf(iw, ih, w, h) > 0)
    val scale = min(1.0, max(w.toDouble() / iw, h.toDouble() / ih))
    val sw = max(1, kotlin.math.ceil(iw * scale).toInt().coerceAtMost(iw))
    val sh = max(1, kotlin.math.ceil(ih * scale).toInt().coerceAtMost(ih))
    // If an image is smaller than the screen, keep its aspect ratio when it is enlarged.
    val fit = min(sw.toDouble() / w, sh.toDouble() / h)
    val cw = (fit * w).toInt().coerceIn(1, sw)
    val ch = (fit * h).toInt().coerceIn(1, sh)
    val x = (sw - cw) / 2
    val y = (sh - ch) / 2
    return WallpaperCrop(sw, sh, x, y, x + cw, y + ch)
}

/** The control only responds to a deliberate vertical finger gesture, never to list inertia. */
internal class HomeSwipe(private val slop: Float) {
    private var x = 0f
    private var y = 0f
    private var horizontal = false
    fun start(px: Float, py: Float) { x = px; y = py; horizontal = false }
    fun move(px: Float, py: Float): Boolean? {
        if (horizontal) return null
        val dy = py - y
        val dx = kotlin.math.abs(px - x)
        if (dx > slop && dx > kotlin.math.abs(dy)) { horizontal = true; return null }
        if (kotlin.math.abs(dy) < slop) return null
        x = px
        y = py
        return dy < 0
    }
}
