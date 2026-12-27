package io.nekohasekai.sagernet.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.text.style.MetricAffectingSpan
import android.view.View
import android.view.ViewGroup
import android.graphics.Canvas
import android.graphics.Paint
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import io.nekohasekai.sagernet.R

internal object NemuFonts {
    data class Face(val key: String, val label: String, val resource: Int)

    private val chinese = listOf(
        Face("huninn", "粉圓體", R.font.face_huninn),
        Face("wenkai", "霞鹜文楷 TC", R.font.face_lxgwwenkaitc),
        Face("xiaowei", "站酷小薇", R.font.face_zcoolxiaowei),
        Face("mashan", "马善政毛笔楷书", R.font.face_mashanzheng),
    )
    private val latin = listOf(
        Face("poppins", "Poppins", R.font.face_poppins),
        Face("outfit", "Outfit", R.font.face_outfit),
        Face("nunito", "Nunito", R.font.face_nunito),
        Face("quicksand", "Quicksand", R.font.face_quicksand),
        Face("comfortaa", "Comfortaa", R.font.face_comfortaa),
        Face("montserrat", "Montserrat", R.font.face_montserrat),
        Face("space", "Space Grotesk", R.font.face_spacegrotesk),
        Face("lora", "Lora", R.font.face_lora),
        Face("playfair", "Playfair Display", R.font.face_playfairdisplay),
        Face("caveat", "Caveat", R.font.face_caveat),
        Face("orbitron", "Orbitron", R.font.face_orbitron),
        Face("plex", "IBM Plex Mono", R.font.face_ibmplexmono),
        Face("jetbrains", "JetBrains Mono", R.font.jetbrains_mono),
    )
    private val fields = listOf("han", "latin", "digits")
    private val cache by lazy { android.util.LruCache<Int, Typeface>(8) }
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("nemubox_fonts", Context.MODE_PRIVATE)
    fun choices(ctx: Context, index: Int): List<Face> =
        listOf(Face("", ctx.getString(R.string.nemu_system), 0)) + if (index == 0) chinese else latin

    fun current(ctx: Context): List<Face> = fields.mapIndexed { i, key ->
        val choices = choices(ctx, i)
        val saved = prefs(ctx).getString(key, "")
        choices.firstOrNull { it.key == saved } ?: choices.first()
    }

    fun save(ctx: Context, choices: List<Face>) {
        prefs(ctx).edit().apply {
            fields.forEachIndexed { index, field -> putString(field, choices[index].key) }
        }.apply()
    }

    fun load(ctx: Context, face: Face): Typeface? {
        if (face.resource == 0) return null
        cache.get(face.resource)?.let { return it }
        return runCatching { ResourcesCompat.getFont(ctx, face.resource) }.getOrNull()
            ?.also { cache.put(face.resource, it) }
    }

    // Operate on complete Unicode code points so emoji and non-Latin scripts keep
    // the system fallback. Index 0 is CJK, 1 Latin letters, 2 decimal digits.
    fun script(cp: Int): Int = when (cp) {
        in 0x3400..0x9fff, in 0xf900..0xfaff, in 0x20000..0x323af,
        in 0x3000..0x303f, in 0xff01..0xff0f, in 0xff1a..0xff20 -> 0
        in 65..90, in 97..122, in 0xc0..0x24f, in 0x1e00..0x1eff -> 1
        in 48..57, in 0xff10..0xff19 -> 2
        in 0xff21..0xff3a, in 0xff41..0xff5a -> 1
        else -> -1
    }

    private class FaceSpan(private val face: Typeface) : MetricAffectingSpan() {
        private fun applyFont(paint: TextPaint) {
            val old = paint.typeface?.style ?: Typeface.NORMAL
            paint.typeface = Typeface.create(face, old)
        }
        override fun updateMeasureState(paint: TextPaint) = applyFont(paint)
        override fun updateDrawState(paint: TextPaint) = applyFont(paint)
    }

    fun style(text: Spannable, faces: List<Typeface?>) {
        text.getSpans(0, text.length, FaceSpan::class.java).forEach { text.removeSpan(it) }
        if (text.isEmpty() || faces.isEmpty()) return
        var i = 0
        while (i < text.length) {
            val start = i
            val category = script(Character.codePointAt(text, i))
            do {
                i += Character.charCount(Character.codePointAt(text, i))
            } while (i < text.length && script(Character.codePointAt(text, i)) == category)
            val face = faces.getOrNull(category) ?: continue
            text.setSpan(FaceSpan(face), start, i, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private var active: List<Typeface?> = emptyList()
    private var revision = 0

    private fun reload(ctx: Context) {
        val picked = current(ctx).map { load(ctx, it) }.takeIf { it.any { face -> face != null } }.orEmpty()
        if (picked != active) {
            active = picked
            revision++
        }
    }

    // Bind once per text field. RecyclerView reuses the watcher for text and payload updates.
    private class Binding(private val field: TextView) : TextWatcher {
        private var version = -1
        private var hint: CharSequence? = null
        private var password = false
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            if (s != null && field.transformationMethod !is PasswordTransformationMethod) style(s, active)
        }

        fun refresh() {
            val secret = field.transformationMethod is PasswordTransformationMethod
            if (version != revision || password != secret) {
                version = revision
                password = secret
                if (!secret) {
                    val value = field.text
                    if (value is Editable) {
                        style(value, active)
                    } else {
                        val copy = android.text.SpannableStringBuilder(value)
                        style(copy, active)
                        field.setText(copy, TextView.BufferType.SPANNABLE)
                    }
                }
                hint = null
            }
            if (field.hint != null && field.hint !== hint) {
                val text = SpannableString(field.hint)
                style(text, active)
                field.hint = text
                hint = field.hint
            }
        }
    }

    private fun bind(view: View) {
        val existing = view.getTag(R.id.nemu_font_binding)
        if (existing == true) return // the font picker draws its own previews
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) bind(view.getChildAt(i))
        } else if (view is TextView) {
            if (existing is Binding) existing.refresh()
            else if (active.isNotEmpty()) {
                val binding = Binding(view)
                view.setTag(R.id.nemu_font_binding, binding)
                binding.refresh()
                view.addTextChangedListener(binding)
            }
        }
    }

    fun attach(root: View) {
        val installed = root.getTag(R.id.nemu_font_root) as? Int
        if (installed == revision || (installed == null && active.isEmpty())) return
        root.setTag(R.id.nemu_font_root, revision)
        if (installed == null) {
            root.viewTreeObserver.addOnGlobalLayoutListener { bind(root) }
            root.viewTreeObserver.addOnScrollChangedListener { bind(root) }
        }
        bind(root)
    }

    fun register(app: android.app.Application) {
        app.registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            private val checkWindows = object : Runnable {
                override fun run() {
                    if (android.os.Build.VERSION.SDK_INT < 29 || active.isEmpty()) return
                    for (view in android.view.inspector.WindowInspector.getGlobalWindowViews()) {
                        if (view.isAttachedToWindow && view.handler?.looper == android.os.Looper.getMainLooper()) attach(view)
                    }
                    handler.postDelayed(this, 220L)
                }
            }
            private val handler = android.os.Handler(android.os.Looper.getMainLooper())
            override fun onActivityResumed(activity: Activity) {
                reload(activity)
                attach(activity.window.decorView)
                handler.removeCallbacks(checkWindows)
                if (active.isNotEmpty()) handler.post(checkWindows)
            }
            override fun onActivityPaused(activity: Activity) { handler.removeCallbacks(checkWindows) }
            override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) {
                if (activity is androidx.fragment.app.FragmentActivity) {
                    activity.supportFragmentManager.registerFragmentLifecycleCallbacks(
                        object : androidx.fragment.app.FragmentManager.FragmentLifecycleCallbacks() {
                            override fun onFragmentResumed(
                                fm: androidx.fragment.app.FragmentManager, f: androidx.fragment.app.Fragment
                            ) {
                                (f as? androidx.fragment.app.DialogFragment)?.dialog?.window?.decorView?.let { attach(it) }
                            }
                        }, true
                    )
                }
            }
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    // Charts and map labels use Canvas directly. Drawing and measuring share the same runs.
    private inline fun runs(paint: Paint, text: String, consume: (Int, Int) -> Unit) {
        val old = paint.typeface
        try {
            var start = 0
            while (start < text.length) {
                val kind = script(Character.codePointAt(text, start))
                var end = start
                do {
                    end += Character.charCount(Character.codePointAt(text, end))
                } while (end < text.length && script(Character.codePointAt(text, end)) == kind)
                paint.typeface = active.getOrNull(kind)?.let { Typeface.create(it, old?.style ?: Typeface.NORMAL) } ?: old
                consume(start, end)
                start = end
            }
        } finally {
            paint.typeface = old
        }
    }

    fun Paint.nemuWidth(text: String): Float {
        if (active.isEmpty()) return measureText(text)
        var width = 0f
        runs(this, text) { start, end -> width += measureText(text, start, end) }
        return width
    }

    fun Canvas.drawNemuText(text: String, x: Float, y: Float, paint: Paint) {
        if (active.isEmpty()) return drawText(text, x, y, paint)
        val align = paint.textAlign
        var left = when (align) {
            Paint.Align.CENTER -> x - paint.nemuWidth(text) / 2f
            Paint.Align.RIGHT -> x - paint.nemuWidth(text)
            else -> x
        }
        try {
            paint.textAlign = Paint.Align.LEFT
            runs(paint, text) { start, end ->
                drawText(text, start, end, left, y, paint)
                left += paint.measureText(text, start, end)
            }
        } finally {
            paint.textAlign = align
        }
    }
}
