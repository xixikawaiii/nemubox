package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.NemuFonts.drawNemuText
import io.nekohasekai.sagernet.ui.NemuFonts.nemuWidth

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import io.nekohasekai.sagernet.ui.motion.SmoothMotion
import kotlin.math.*

class PlanetView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {
    private val sphere = EarthSurface(context)
    private val density = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
    }
    private val moonlight = 0xFFD4E6FF.toInt()
    private val amber = 0xFFFFCA7D.toInt()
    private val path = Path()
    private val zones = ArrayList<RectF>()
    private var center = GeoPoint(26.0, 119.0)
    private val cx get() = width * .5f
    private val cy get() = height * .5f
    private var zoom = 1f
    private val radius get() = min(width, height) * .416f * zoom
    private var software: Bitmap? = null
    private var softwareCenter: GeoPoint? = null
    private val pinch = android.view.ScaleGestureDetector(context,
        object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: android.view.ScaleGestureDetector): Boolean {
                moved = true
                zoom = boundedPlanetZoom(zoom * detector.scaleFactor)
                refresh()
                return true
            }
        }).apply { isQuickScaleEnabled = false }
    private var places = emptyList<Place>()
    private var origin: Place? = null
    private var exit: Place? = null
    private var arc: FlightArc? = null
    private var upload = 0L
    private var download = 0L
    private var freshUntil = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var moved = false
    init {
        addView(sphere, LayoutParams(-1, -1))
        isClickable = true
        isFocusable = true
        setOnClickListener { zoom = 1f; recenter() }
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { refresh() }
    private fun refresh() {
        sphere.camera(center, radius)
        invalidate()
    }
    internal fun route(start: Place?, end: Place?, nodes: List<Place>) {
        places = nodes
        if (origin == start && exit == end) { invalidate(); return }
        origin = start
        exit = end
        arc = if (start != null && end != null) FlightArc(start.point, end.point) else null
        recenter()
    }
    internal fun focus(place: Place) {
        center = place.point
        refresh()
    }
    internal fun recenter() {
        center = arc?.midPoint() ?: exit?.point ?: origin?.point ?: GeoPoint(26.0, 119.0)
        refresh()
    }
    internal fun traffic(tx: Long, rx: Long, ttl: Long) {
        upload = tx
        download = rx
        freshUntil = SystemClock.uptimeMillis() + ttl
        invalidate()
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        pinch.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                moved = false
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_POINTER_DOWN -> moved = true
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && radius > 0f) {
                val factor = 58.0 / radius
                val dx = e.x - lastX
                val dy = e.y - lastY
                if (!moved && abs(dx) + abs(dy) < density * 2) return true
                moved = true
                center = GeoPoint((center.lat + dy * factor).coerceIn(-89.9, 89.9),
                    (center.lon - dx * factor + 540.0) % 360.0 - 180.0)
                refresh()
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val remaining = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(remaining)
                lastY = e.getY(remaining)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent.requestDisallowInterceptTouchEvent(false)
                if (!moved && e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        lastX = e.x
        lastY = e.y
        return true
    }

    private fun point(p: Vec3) = PointF(cx + radius * p.x.toFloat(), cy - radius * p.y.toFloat())
    private fun dot(c: Canvas, p: PointF, color: Int, size: Float) {
        ink.style = Paint.Style.FILL
        ink.color = color
        ink.alpha = 46
        c.drawCircle(p.x, p.y, size * density * 2.35f, ink)
        ink.alpha = 255
        c.drawCircle(p.x, p.y, size * density, ink)
    }
    private fun label(c: Canvas, p: PointF, text: String, color: Int, size: Float, pin: Int = 0): Boolean {
        val pad = density * 5
        ink.textSize = size * density
        ink.isFakeBoldText = pin != 0
        val value = text.take(17)
        val half = ink.nemuWidth(value) / 2 + pad
        if (width < half * 2 || height < pad * 5) return false
        val x = p.x.coerceIn(half, width - half)
        val y = (p.y + pin * density * 20f).coerceIn(pad * 2.5f, height - pad * 2.5f)
        val rect = RectF(x - half, y - pad * 2.15f, x + half, y + pad * 2.15f)
        if (pin == 0 && zones.any { RectF.intersects(it, rect) }) return false
        zones.add(rect)
        ink.style = Paint.Style.FILL
        if (pin != 0) {
            ink.color = 0xDD0C121C.toInt()
            c.drawRoundRect(rect, pad * 2, pad * 2, ink)
        }
        ink.color = color
        val baseline = y - (ink.ascent() + ink.descent()) * .5f
        ink.setShadowLayer(3f*density, 0f, 0f, 0xFF05080E.toInt())
        c.drawNemuText(value, x, baseline, ink)
        ink.clearShadowLayer()
        ink.isFakeBoldText = false
        return true
    }
    private fun drawArc(c: Canvas, camera: PlanetCamera, route: FlightArc) {
        if (route.distanceKm < 5.0) return
        fun visible(t: Double): PointF? {
            val q = camera.project(route.route(t))
            return if (q.z >= 0.0 || q.x*q.x + q.y*q.y > 1.0) point(q) else null
        }
        path.reset()
        var pen = false
        for (k in 0..80) {
            val q = visible(k / 80.0)
            if (q == null) { pen = false; continue }
            if (pen) path.lineTo(q.x,q.y) else path.moveTo(q.x,q.y)
            pen = true
        }
        ink.style = Paint.Style.STROKE
        ink.color = moonlight
        ink.alpha = 36
        ink.strokeWidth = density * 6f
        c.drawPath(path,ink)
        val a = point(camera.project(route.origin.unit))
        val b = point(camera.project(route.exit.unit))
        if (a != b) ink.shader = LinearGradient(a.x,a.y,b.x,b.y,moonlight,amber,Shader.TileMode.CLAMP)
        ink.alpha = 255
        ink.strokeWidth = density * 1.45f
        c.drawPath(path,ink)
        ink.shader = null
        val mid = visible(.57)
        val next = visible(.61)
        if (mid != null && next != null) {
            val angle = atan2(next.y-mid.y,next.x-mid.x)
            ink.color = Color.WHITE
            for (sign in listOf(-1f, 1f)) {
                val v = angle + sign * .58f
                c.drawLine(next.x,next.y,next.x - density*6*cos(v),next.y - density*6*sin(v),ink)
            }
        }
        val now = SystemClock.uptimeMillis()
        if (now >= freshUntil || !SmoothMotion.isEnabled() || upload + download <= 0) return
        fun pulses(rate: Long, reverse: Boolean) {
            if (rate <= 0) return
            val count = when { rate > 2000000L -> 4; rate > 100000L -> 2; else -> 1 }
            val phase = (now % 1750L) / 1750.0
            for (k in 0 until count) {
                val u = (phase + k.toDouble() / count) % 1.0
                visible(if (reverse) 1.0-u else u)?.let { dot(c, it, if (reverse) amber else moonlight, 2.1f) }
            }
        }
        pulses(upload,false)
        pulses(download,true)
        postInvalidateDelayed(33)
    }
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (radius < 1f) return
        val camera = PlanetCamera(center)
        zones.clear()
        if (sphere.unavailable || !canvas.isHardwareAccelerated) {
            if (software == null || softwareCenter != center) {
                software = PlanetAtlas.softwareDisc(camera)
                softwareCenter = center
            }
            ink.style = Paint.Style.FILL
            ink.color = 0xFF080F1C.toInt()
            canvas.drawCircle(cx, cy, radius, ink)
            ink.isFilterBitmap = true
            software?.let {
                canvas.drawBitmap(it, null, RectF(cx-radius, cy-radius, cx+radius, cy+radius), ink)
            }
        }
        arc?.let { drawArc(canvas,camera,it) }
        fun pin(p: Place?, color: Int, direction: Int) {
            if (p == null) return
            val v = camera.project(p.point.unit)
            if (v.z <= 0) return
            val loc = point(v)
            if (loc.x !in 0f..width.toFloat() || loc.y !in 0f..height.toFloat()) return
            dot(canvas,loc,color,4f)
            label(canvas,loc,PlanetAtlas.regions.fullName(p),color,12f,direction)
        }
        // Put endpoint labels on opposite sides of the line, even after rotating south.
        val southbound = arc?.let {
            camera.project(it.origin.unit).y > camera.project(it.exit.unit).y
        } == true
        val direction = if (southbound) -1 else 1
        if (origin?.point != exit?.point) pin(origin,moonlight,direction)
        pin(exit,amber,-direction)
        // Draw all node dots. Favor the front-facing labels and avoid collisions.
        val visible = places.mapNotNull { place ->
            if (place == origin || place == exit) return@mapNotNull null
            val v = camera.project(place.point.unit)
            if (v.z < .025) null else place to v
        }.sortedByDescending { it.second.z }
        for ((place, v) in visible) {
            val pos = point(v)
            if (zones.none { it.contains(pos.x,pos.y) }) dot(canvas,pos,0xFFFFD39B.toInt(),2.3f)
            val title = PlanetAtlas.regions.fullName(place)
            if (!label(canvas, PointF(pos.x,pos.y - density*15),title,0xFFFFF4DE.toInt(),10.5f)) {
                label(canvas, PointF(pos.x,pos.y + density*15),title,0xFFFFF4DE.toInt(),10.5f)
            }
        }
    }
}
