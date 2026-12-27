package io.nekohasekai.sagernet.ui

import kotlin.math.abs

/** Slot coordinates are measured after LinearLayout resolves weights, margins and RTL. */
internal class TabLens(private val slop: Float) {
    private var centers = FloatArray(0)
    private var widths = FloatArray(0)
    private var downX = 0f
    private var downY = 0f
    private var pressed = -1
    var dragging = false
        private set
    val tracking get() = pressed >= 0

    fun resize(count: Int) {
        cancel()
        if (centers.size != count) {
            centers = FloatArray(count)
            widths = FloatArray(count)
        }
    }

    fun slot(index: Int, left: Int, right: Int) {
        centers[index] = (left + right) * .5f
        widths[index] = (right - left).coerceAtLeast(0).toFloat()
    }

    fun center(index: Int) = centers[index]
    fun matches(index: Int, left: Int, right: Int) = index in centers.indices &&
        centers[index] == (left + right) * .5f && widths[index] == (right - left).toFloat()

    fun nearest(x: Float): Int {
        var best = -1
        var distance = Float.POSITIVE_INFINITY
        for (i in centers.indices) {
            val d = abs(x - centers[i])
            if (widths[i] > 0 && d < distance) {
                best = i
                distance = d
            }
        }
        return best
    }

    fun press(x: Float, y: Float): Boolean {
        cancel()
        downX = x
        downY = y
        pressed = nearest(x)
        return tracking
    }

    fun move(x: Float, y: Float, height: Int) {
        if (!tracking) return
        val dx = abs(x - downX)
        val dy = abs(y - downY)
        if (!x.isFinite() || !y.isFinite() || y < -slop || y > height + slop ||
            (!dragging && dy > slop && dy > dx)) {
            cancel()
        } else if (dx > slop) {
            dragging = true
        }
    }

    // Clear the pointer before dispatch. performClick can synchronously re-enter select().
    fun release(x: Float, y: Float, height: Int, click: (Int) -> Unit) {
        move(x, y, height)
        val target = if (dragging) nearest(x) else pressed
        cancel()
        if (target >= 0) click(target)
    }

    fun cancel() {
        pressed = -1
        dragging = false
    }

    // Updated in place so the gesture and drawing paths need no frame-sized allocations.
    var x = 0f
        private set
    var halfWidth = 0f
        private set
    var halfHeight = 0f
        private set

    fun position(finger: Float, lift: Float, width: Int, height: Int, innerHeight: Int) {
        val i = nearest(finger)
        if (i < 0 || width <= 0 || height <= 0) {
            halfWidth = 0f
            halfHeight = 0f
            return
        }
        val t = lift.coerceIn(0f, 1f)
        halfWidth = minOf(width * .5f, widths[i] * (.5f + .08f * t))
        halfHeight = (innerHeight + (height * 1.10f - innerHeight) * t) * .5f
        x = finger.coerceIn(halfWidth, width - halfWidth)
    }

    fun overlaps(left: Int, right: Int) = left < x + halfWidth && right > x - halfWidth

    companion object {
        const val PRESS_MS = 120L
        const val SETTLE_MS = 285L
    }
}
