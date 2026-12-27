package io.nekohasekai.sagernet.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.LinearLayout
import io.nekohasekai.sagernet.ui.motion.SmoothMotion
import io.nekohasekai.sagernet.ui.motion.TouchOriginTracker

/** A single moving clip shared by the glass and both sides of the ink transition. */
class GlassTabs(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    private val lens = TabLens(ViewConfiguration.get(context).scaledTouchSlop.toFloat())
    private val mask = Path()
    private val bounds = RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * .8f
    }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF003932.toInt() }
    private val density = resources.displayMetrics.density
    private var dark = false
    private lateinit var drawActive: (Canvas, Int) -> Unit
    private var selected = -1
    private var pointer = -1
    private var center = 0f
    private var lift = 0f
    private var fromX = 0f
    private var toX = 0f
    private var fromLift = 0f
    private var toLift = 0f
    private val motion = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = SmoothMotion.smoothOutInterpolator
        addUpdateListener {
            val t = it.animatedFraction
            if (!lens.dragging) center = fromX + (toX - fromX) * t
            lift = fromLift + (toLift - fromLift) * t
            invalidate()
        }
    }

    internal fun configure(color: Int, night: Boolean, render: (Canvas, Int) -> Unit) {
        clipToPadding = false
        fill.color = color
        dark = night
        drawActive = render
    }

    internal fun setPaletteFill(color: Int) {
        fill.color = color
        invalidate()
    }

    internal fun select(index: Int, animate: Boolean) {
        selected = index
        for (i in 0 until childCount) getChildAt(i).isSelected = i == index
        lens.cancel()
        if (isLaidOut) settle(animate)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rim.shader = LinearGradient(0f, 0f, 0f, h.coerceAtLeast(1).toFloat(),
            intArrayOf(Color.WHITE, 0x36FFFFFF, 0xBBFFFFFF.toInt()), null, Shader.TileMode.CLAMP)
    }

    private var measuredSlots = false
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // The service row can disappear above us on release. A change of top alone
        // must not interrupt the return animation.
        if (measuredSlots && (0 until childCount).all {
                val child = getChildAt(it)
                lens.matches(it, child.left, child.right)
            }) return
        motion.cancel()
        lens.resize(childCount)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            lens.slot(i, child.left, child.right)
        }
        measuredSlots = true
        if (selected >= 0) settle(false)
    }

    private fun settle(animate: Boolean) {
        if (selected >= 0 && measuredSlots) moveTo(lens.center(selected), 0f, animate)
    }

    private fun moveTo(x: Float, targetLift: Float, animate: Boolean) {
        motion.cancel()
        if (!animate || !SmoothMotion.isEnabled()) {
            center = x
            lift = 0f
            invalidate()
            return
        }
        fromX = center
        fromLift = lift
        toX = x
        toLift = targetLift
        motion.duration = if (targetLift > 0f) TabLens.PRESS_MS else TabLens.SETTLE_MS
        motion.start()
    }

    private fun abort() {
        lens.cancel()
        pointer = -1
        settle(true)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) =
        isEnabled && measuredSlots && selected >= 0 && ev.actionMasked == MotionEvent.ACTION_DOWN

    // Each real, focusable child owns its accessibility action and receives performClick once.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (!isEnabled || !lens.press(event.x, event.y)) return false
            TouchOriginTracker.recordTouchEvent(event)
            pointer = event.getPointerId(0)
            moveTo(lens.center(lens.nearest(event.x)), 1f, true)
            return true
        }
        if (!lens.tracking) return true
        if (!isEnabled || event.pointerCount != 1 || event.getPointerId(0) != pointer) {
            abort()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                lens.move(event.x, event.y, height)
                if (!lens.tracking) abort()
                else if (lens.dragging) {
                    center = event.x.coerceIn(0f, width.toFloat())
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                pointer = -1
                val previous = selected
                lens.release(event.x, event.y, height) { getChildAt(it).performClick() }
                // The host synchronously selects a changed destination.
                if (selected == previous) settle(true)
            }
            else -> abort()
        }
        return true
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus && lens.tracking) abort()
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        lens.cancel()
        settle(false)
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!measuredSlots || selected < 0) return super.dispatchDraw(canvas)
        lens.position(center, lift, width, height, getChildAt(selected).height)
        if (lens.halfWidth <= 0f || lens.halfHeight <= 0f) return super.dispatchDraw(canvas)
        val cy = height * .5f
        bounds.set(lens.x - lens.halfWidth, cy - lens.halfHeight,
            lens.x + lens.halfWidth, cy + lens.halfHeight)
        val radius = minOf(lens.halfWidth, lens.halfHeight)
        mask.rewind()
        mask.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        val outside = canvas.save()
        // Inverse clipping also works on API 21, without clipOutPath or a bitmap layer.
        mask.fillType = Path.FillType.INVERSE_WINDING
        canvas.clipPath(mask)
        super.dispatchDraw(canvas)
        if (lift > 0f) {
            for (i in 3 downTo 1) {
                val spread = density * lift * i
                shadow.alpha = ((if (dark) 17 else 10) * lift).toInt()
                canvas.drawRoundRect(bounds.left - spread, bounds.top, bounds.right + spread,
                    bounds.bottom + spread * 1.7f, radius + spread, radius + spread, shadow)
            }
        }
        canvas.restoreToCount(outside)
        mask.fillType = Path.FillType.WINDING
        fill.alpha = 255 - ((if (dark) 14 else 34) * lift).toInt()
        canvas.drawPath(mask, fill)
        val inside = canvas.save()
        canvas.clipPath(mask)
        // A shared optical center displaces the ink most at the rim. Only intersecting
        // items are redrawn, so a boundary can split a glyph without switching pages.
        val scale = 1f + .10f * lift
        canvas.scale(scale, scale, lens.x, cy)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (lens.overlaps(child.left, child.right)) drawActive(canvas, i)
        }
        canvas.restoreToCount(inside)
        if (lift > 0f) {
            rim.alpha = (lift * if (dark) 160 else 225).toInt()
            canvas.drawPath(mask, rim)
        }
    }
}
