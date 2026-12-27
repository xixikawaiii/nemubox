package io.nekohasekai.sagernet.ui

import android.app.Dialog
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.SpannableString
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.utils.Theme
import kotlin.math.roundToInt

class FontStyleDialog : DialogFragment() {
    private var active = 0
    private lateinit var picked: MutableList<NemuFonts.Face>

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", active)
        if (::picked.isInitialized) outState.putStringArray("choices", picked.map { it.key }.toTypedArray())
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val dm = resources.displayMetrics
        fun dp(size: Int) = (size * dm.density).roundToInt()
        val primary = ctx.getColorAttr(android.R.attr.textColorPrimary)
        val accent = Theme.resolveReadableThemeColor(ctx, Theme.getPrimaryColor(ctx), minimumContrast = 3.0)
        fun pill(alpha: Int) = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(ColorUtils.setAlphaComponent(accent, alpha))
        }
        active = savedInstanceState?.getInt("tab")?.coerceIn(0, 2) ?: 0
        picked = NemuFonts.current(ctx).toMutableList()
        savedInstanceState?.getStringArray("choices")?.forEachIndexed { index, name ->
            NemuFonts.choices(ctx, index).firstOrNull { it.key == name }?.let { picked[index] = it }
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), 0)
        }
        val preview = TextView(ctx).apply {
            setTag(R.id.nemu_font_binding, true)
            gravity = Gravity.CENTER
            setTextColor(primary)
            textSize = 17f
            setPadding(dp(6), dp(12), dp(6), dp(12))
            background = pill(19)
        }
        container.addView(preview, LinearLayout.LayoutParams(-1, -2))
        val switcher = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(8))
        }
        container.addView(switcher, LinearLayout.LayoutParams(-1, -2))
        val list = ListView(ctx).apply {
            setTag(R.id.nemu_font_binding, true)
            divider = null
            isVerticalScrollBarEnabled = true
        }
        container.addView(list, LinearLayout.LayoutParams(-1, (dm.heightPixels - dp(350)).coerceIn(dp(100), dp(325))))
        val options = (0..2).map { NemuFonts.choices(ctx, it) }
        val adapter = object : BaseAdapter() {
            override fun getCount() = options[active].size
            override fun getItem(position: Int) = options[active][position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = (convertView as? TextView) ?: TextView(ctx).apply {
                    minHeight = dp(54)
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(8), dp(8))
                    compoundDrawablePadding = dp(6)
                }
                val face = getItem(position)
                val chosen = picked[active] == face
                val font = NemuFonts.load(ctx, face)
                row.typeface = font ?: Typeface.DEFAULT
                row.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (active == 2) 15f else 17f)
                row.text = when {
                    face.resource == 0 -> face.label
                    active == 2 -> "0123456789   " + face.label
                    active == 0 -> face.label + "   山海星光"
                    else -> face.label + "   Aa Gg"
                }
                row.isSelected = chosen
                row.background = if (chosen) pill(23) else null
                row.setTextColor(if (chosen) accent else primary)
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (chosen) R.drawable.ic_baseline_check_24 else 0, 0)
                row.compoundDrawablesRelative[2]?.mutate()?.setTint(accent)
                return row
            }
        }
        fun refresh(scroll: Boolean) {
            val sample = SpannableString("nemubox   Aa Bb   0123456789\n" + getString(R.string.nemu_sample))
            NemuFonts.style(sample, picked.map { NemuFonts.load(ctx, it) })
            preview.text = sample
            for (i in 0..2) {
                val tab = switcher.getChildAt(i) as TextView
                tab.isSelected = i == active
                tab.background = if (tab.isSelected) pill(33) else null
                tab.setTextColor(if (tab.isSelected) accent else primary)
            }
            adapter.notifyDataSetChanged()
            if (scroll) list.setSelection(options[active].indexOf(picked[active]).coerceAtLeast(0))
        }
        listOf(R.string.nemu_han, R.string.nemu_letters, R.string.nemu_digits).forEachIndexed { i, label ->
            switcher.addView(TextView(ctx).apply {
                setText(label)
                gravity = Gravity.CENTER
                textSize = 15f
                isFocusable = true
                setOnClickListener { active = i; refresh(true) }
            }, LinearLayout.LayoutParams(0, dp(46), 1f))
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, index, _ ->
            picked[active] = options[active][index]
            refresh(false)
        }
        refresh(true)
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.nemu_font_settings)
            .setView(container)
            .setPositiveButton(R.string.nemu_apply) { _, _ ->
                if (picked != NemuFonts.current(ctx)) {
                    NemuFonts.save(ctx, picked)
                    (activity as? ThemedActivity)?.requestRecreateOnce() ?: activity?.recreate()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.nemu_reset, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                for (i in 0..2) picked[i] = options[i].first()
                refresh(true)
            }
        }
        return dialog
    }
}
