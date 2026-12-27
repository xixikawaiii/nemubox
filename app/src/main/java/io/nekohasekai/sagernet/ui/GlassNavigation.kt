package io.nekohasekai.sagernet.ui

import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.databinding.LayoutMainBinding
import io.nekohasekai.sagernet.ui.motion.SmoothMotion
import io.nekohasekai.sagernet.utils.Theme
import kotlin.math.roundToInt

internal enum class GlassPage(val key: String, val destination: Int, val label: Int, val icon: Int) {
    NODES("nodes", R.id.nav_configuration, R.string.glass_nodes, R.drawable.ic_glass_round_nodes),
    GROUPS("groups", R.id.nav_group, R.string.menu_group, R.drawable.ic_glass_round_groups),
    SETTINGS("settings", R.id.nav_settings, R.string.settings, R.drawable.ic_glass_round_settings),
    GLOBE("globe", R.id.nav_globe, R.string.glass_globe, R.drawable.ic_glass_round_globe)
}

internal fun View.dip(n: Int) = (n * resources.displayMetrics.density).roundToInt()

/** The two fades are independent so the middle stays completely clear. */
private class CornerLight(private val dark: Boolean) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fades = emptyList<Shader>()

    override fun onBoundsChange(rect: Rect) {
        val radius = minOf(rect.height().toFloat(), rect.width() * .43f).coerceAtLeast(1f)
        val tint = if (dark) 0x42F1FAFF else 0xB5FFFFFF.toInt()
        fades = listOf(rect.left, rect.right).map {
            RadialGradient(it.toFloat(), rect.bottom.toFloat(), radius, tint, 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
    }

    override fun draw(canvas: Canvas) {
        for (fade in fades) {
            paint.shader = fade
            canvas.drawRect(bounds, paint)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The background is sampled once at low resolution. The edge highlights remain pixel sharp. */
internal class GlassPanel(
    private val owner: View, private val radius: Int,
    private val active: Boolean = false, private val backdrop: PageBackdrop? = null,
    private val thin: Boolean = false,
    private var glassColor: Int? = null,
) : Drawable() {
    private val dark = Theme.isBlackTheme(owner.context) || Theme.usingNightMode(owner.context)
    private val boundsF = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shape = Path()
    private val position = IntArray(2)
    private val origin = IntArray(2)
    private var strength = 255
    private lateinit var fill: LinearGradient
    private lateinit var rim: LinearGradient
    private val curve = owner.dip(radius).toFloat()
    private val line = owner.resources.displayMetrics.density * .95f
    override fun onBoundsChange(rect: Rect) {
        boundsF.set(rect)
        boundsF.inset(line, line)
        shape.reset()
        shape.addRoundRect(boundsF, curve, curve, Path.Direction.CW)
        val colors = when {
            thin && dark && active -> intArrayOf(0xCD286960.toInt(), 0x94213539.toInt())
            thin && dark -> intArrayOf(0xB9374652.toInt(), 0x8C16232B.toInt())
            thin && active -> intArrayOf(0xB3DAFFF2.toInt(), 0x8099E3D4.toInt())
            thin -> intArrayOf(0xBAFFFFFF.toInt(), 0x76E3F3F9)
            active && dark -> intArrayOf(0xDD347C77.toInt(), 0xB522605E.toInt())
            active -> intArrayOf(0xD0D4F4E4.toInt(), 0xA0AAE8D8.toInt())
            dark -> intArrayOf(0xAD304449.toInt(), 0xC0132029.toInt())
            else -> intArrayOf(0xC3FFFFFF.toInt(), 0x96F1FCF6.toInt())
        }
        val tinted = glassColor?.let { tint ->
            intArrayOf(
                ColorUtils.setAlphaComponent(ColorUtils.blendARGB(tint, Color.WHITE, if (dark) .08f else .16f), Color.alpha(colors[0])),
                ColorUtils.setAlphaComponent(ColorUtils.blendARGB(tint, Color.BLACK, .06f), Color.alpha(colors[1])),
            )
        } ?: colors
        fill = LinearGradient(0f, 0f, rect.width() * .16f, rect.height().coerceAtLeast(1).toFloat(),
            tinted, null, Shader.TileMode.CLAMP)
        rim = LinearGradient(0f, 0f, rect.width() * .54f, rect.height().coerceAtLeast(1).toFloat(),
            intArrayOf(if (dark) 0x95FFFFFF.toInt() else Color.WHITE, 0x32FFFFFF,
                if (dark) 0x54BBE7DF else 0x88FFFFFF.toInt()), null, Shader.TileMode.CLAMP)
    }
    fun setGlassColor(color: Int?) {
        if (glassColor == color) return
        glassColor = color
        onBoundsChange(bounds)
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        if (boundsF.isEmpty) return
        val base = backdrop
        val frost = base?.frost
        if (base != null && frost != null && base.width > 0) {
            owner.getLocationInWindow(position)
            base.getLocationInWindow(origin)
            val save = canvas.save()
            canvas.clipPath(shape)
            // A small magnification inside the lens gives the glass a refractive edge.
            canvas.scale(1.06f, 1.08f, boundsF.centerX(), boundsF.centerY())
            canvas.translate((origin[0] - position[0]).toFloat(), (origin[1] - position[1]).toFloat())
            canvas.scale(base.width.toFloat() / frost.width, base.height.toFloat() / frost.height)
            paint.shader = null
            paint.alpha = strength * 4 / 5
            canvas.drawBitmap(frost, 0f, 0f, paint)
            canvas.restoreToCount(save)
        }
        paint.alpha = strength
        paint.style = Paint.Style.FILL
        paint.shader = fill
        canvas.drawPath(shape, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = line
        paint.shader = rim
        canvas.drawPath(shape, paint)
    }
    override fun setAlpha(alpha: Int) { strength = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Drawable opacity")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal class GlassNavigation(private val host: MainActivity, private val b: LayoutMainBinding) {
    private val tabs = b.glassTabs
    private val dark = Theme.isBlackTheme(host) || Theme.usingNightMode(host)
    private var palette = DockPaletteStore.current(host, dark)
    private var selected: GlassPage? = null
    private val tabScale = io.nekohasekai.sagernet.utils.UiScaleManager.dockFactor().coerceIn(.76f, 1.22f)
    private class TabItem(
        val surface: LinearLayout, val icon: ImageView, val label: TextView, val activeIcon: Drawable,
        var activeInk: Int,
    ) {
        // Reuse the real single-line layout, including ellipsis, font spans and RTL alignment.
        fun drawActive(canvas: Canvas) {
            val save = canvas.save()
            canvas.translate(surface.left.toFloat(), surface.top.toFloat())
            val image = canvas.save()
            canvas.translate(icon.left.toFloat(), icon.top.toFloat())
            canvas.concat(icon.imageMatrix)
            activeIcon.bounds = icon.drawable.bounds
            activeIcon.draw(canvas)
            canvas.restoreToCount(image)
            val line = label.layout
            if (line != null && line.lineCount > 0) {
                canvas.clipRect(label.left, label.top, label.right, label.bottom)
                canvas.translate(
                    (label.left + label.compoundPaddingLeft - label.scrollX).toFloat(),
                    (label.top + label.baseline - line.getLineBaseline(0) - label.scrollY).toFloat()
                )
                val paint = line.paint
                val ink = paint.color
                val bold = paint.isFakeBoldText
                paint.color = activeInk
                paint.isFakeBoldText = true
                line.draw(canvas)
                paint.isFakeBoldText = bold
                paint.color = ink
            }
            canvas.restoreToCount(save)
        }
    }

    private val items = GlassPage.values().map { page ->
        val surface = LinearLayout(host).apply {
            id = page.destination
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isFocusable = true
            isClickable = true
            contentDescription = host.getString(page.label)
            setOnClickListener {
                if (!host.isCurrentFragment(page.destination)) host.displayFragmentWithId(page.destination)
            }
        }
        val extent = (surface.dip(19) * tabScale).roundToInt()
        val icon = ImageView(host).apply {
            setImageDrawable(requireNotNull(AppCompatResources.getDrawable(host, page.icon)).mutate())
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = TextView(host).apply {
            gravity = Gravity.CENTER
            isSingleLine = true
            // Keep the Layout in view coordinates even before TextView's first scroll pass.
            setHorizontallyScrolling(false)
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 11f * tabScale
            includeFontPadding = false
            setText(page.label)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // Center the icon and label together as one vertical group, not separately.
        surface.addView(icon, LinearLayout.LayoutParams(extent, extent).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        surface.addView(label, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = surface.dip(3)
            gravity = Gravity.CENTER_HORIZONTAL
        })
        tabs.addView(surface, LinearLayout.LayoutParams(0, -1, 1f).apply {
            marginStart = surface.dip(1)
            marginEnd = surface.dip(1)
        })
        val activeIcon = requireNotNull(AppCompatResources.getDrawable(host, page.icon)).mutate()
        activeIcon.setTint(palette.activeInk)
        val tab = TabItem(surface, icon, label, activeIcon, palette.activeInk)
        val ink = palette.inactiveInk
        tab.label.setTextColor(ink)
        tab.icon.imageTintList = ColorStateList.valueOf(ink)
        tab
    }

    init {
        tabs.background = GlassPanel(tabs, 26, backdrop = b.pageBackdrop, glassColor = palette.glassColor)
        tabs.configure(palette.activeFill, dark) { canvas, index ->
            items[index].drawActive(canvas)
        }
        b.cornerLight.background = CornerLight(dark)
        b.pageBackdrop.onSampleChanged = {
            tabs.invalidate()
        }
        b.fab.compatElevation = 0f
        b.fab.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        updateLens(false)
        b.fab.syncProgressSize(tabs.dip(NodePresentation.FAB_DIAMETER_DP), tabs.dip(NodePresentation.FAB_RING_DP))
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val safeWidth = (view.width.takeIf { it > 0 } ?: view.resources.displayMetrics.widthPixels) -
                bars.left - bars.right
            val dockWidth = minOf(view.dip(540), (safeWidth - view.dip(22)).coerceAtLeast(1))
            b.glassDock.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                width = dockWidth
                bottomMargin = bars.bottom + view.dip(NodePresentation.DOCK_BOTTOM_GAP_DP)
                leftMargin = bars.left
                rightMargin = bars.right
            }
            val density = view.resources.displayMetrics.density
            val tabWidth = view.dip(NodePresentation.dockWidthDp((safeWidth / density).toInt(), tabScale))
                .coerceAtMost(dockWidth)
            if (tabs.layoutParams.width != tabWidth) tabs.updateLayoutParams { width = tabWidth }
            val rightGap = NodePresentation.launchRightMargin(
                dockWidth, tabWidth, view.dip(NodePresentation.SERVICE_ROW_WIDTH_DP)
            )
            b.serviceRow.updateLayoutParams<LinearLayout.LayoutParams> {
                rightMargin = rightGap
            }
            b.fragmentHolder.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = if (selected == GlassPage.NODES) 0 else
                    maxOf(view.dip(68), bars.bottom + view.dip(NodePresentation.DOCK_HEIGHT_DP + 4))
                leftMargin = bars.left
                rightMargin = bars.right
            }
            insets
        }
        b.root.addOnLayoutChangeListener { view, l, _, r, _, oldL, _, oldR, _ ->
            if (r - l != oldR - oldL) ViewCompat.requestApplyInsets(view)
        }
    }

    fun refreshPalette() {
        palette = DockPaletteStore.current(host, dark)
        items.forEach { item ->
            item.activeInk = palette.activeInk
            item.activeIcon.setTint(palette.activeInk)
            item.label.setTextColor(palette.inactiveInk)
            item.icon.imageTintList = ColorStateList.valueOf(palette.inactiveInk)
        }
        tabs.setPaletteFill(palette.activeFill)
        (tabs.background as? GlassPanel)?.setGlassColor(palette.glassColor)
    }

    fun select(fragment: ToolbarFragment?, animate: Boolean) {
        val page = when (fragment) {
            is ConfigurationFragment, null -> GlassPage.NODES
            is GroupFragment -> GlassPage.GROUPS
            is GlobeFragment -> GlassPage.GLOBE
            else -> GlassPage.SETTINGS
        }
        b.cornerLight.visibility = if (page == GlassPage.NODES) View.VISIBLE else View.GONE
        b.serviceRow.visibility = when {
            page != GlassPage.NODES -> View.GONE
            hidden -> View.INVISIBLE
            else -> View.VISIBLE
        }
        if (page != GlassPage.NODES) b.servicePhase.visibility = View.GONE
        if (selected == page) return
        selected = page
        setPanelHidden(false, false)
        ViewCompat.requestApplyInsets(b.root)
        b.pageBackdrop.show(page, host)
        tabs.select(page.ordinal, animate)
    }

    private fun updateLens(connected: Boolean) {
        b.fab.lens = GlassPanel(b.fab, 28, active = connected, thin = true)
        b.fab.imageTintList = ColorStateList.valueOf(when {
            dark && connected -> 0xFFD2FFF0.toInt()
            dark -> 0xFFF3F9FF.toInt()
            connected -> 0xFF005A4D.toInt()
            else -> 0xFF183D50.toInt()
        })
    }

    fun stateChanged(state: BaseService.State, animate: Boolean) {
        updateLens(state.connected)
        if (selected != GlassPage.NODES) b.servicePhase.visibility = View.GONE
        if (!state.started) setPanelHidden(false, animate)
    }

    private val swipe = HomeSwipe(android.view.ViewConfiguration.get(host).scaledTouchSlop.toFloat())
    private var tracking = false
    private var hidden = false

    fun observeTouch(e: android.view.MotionEvent) {
        if (selected != GlassPage.NODES || b.menuScrimOverlay.isShown) {
            tracking = false
            return
        }
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                tracking = e.rawY < b.glassDock.top + tabs.top
                swipe.start(e.rawX, e.rawY)
            }
            android.view.MotionEvent.ACTION_MOVE -> if (tracking && e.pointerCount == 1) {
                swipe.move(e.rawX, e.rawY)?.let { setPanelHidden(it, true) }
            }
            else -> tracking = false
        }
    }

    private fun setPanelHidden(value: Boolean, animate: Boolean) {
        if (value == hidden) return
        hidden = value
        b.serviceRow.animate().cancel()
        if (selected != GlassPage.NODES) {
            b.serviceRow.alpha = 1f
            b.serviceRow.translationY = 0f
            return
        }
        b.serviceRow.visibility = View.VISIBLE
        val end = if (value) 0f else 1f
        val shift = if (value) tabs.dip(12).toFloat() else 0f
        if (animate && SmoothMotion.isEnabled()) {
            b.serviceRow.animate().alpha(end).translationY(shift).setDuration(165)
                .withEndAction { if (hidden) b.serviceRow.visibility = View.INVISIBLE }.start()
        } else {
            b.serviceRow.alpha = end
            b.serviceRow.translationY = shift
            if (value) b.serviceRow.visibility = View.INVISIBLE
        }
    }

}
