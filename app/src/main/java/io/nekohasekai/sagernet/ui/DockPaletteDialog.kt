package io.nekohasekai.sagernet.ui

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.utils.Theme
import kotlin.math.roundToInt

/** Draft changes are previewed immediately; only Apply writes preferences. */
class DockPaletteDialog : DialogFragment() {
    private lateinit var picked: MutableList<NodePresentation.TabPalette>
    private var themeIndex = 0
    private var role = 0
    private var tab = 0

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("theme", themeIndex)
        outState.putInt("role", role)
        outState.putInt("tab", tab)
        if (::picked.isInitialized) outState.putIntArray("colors", IntArray(8) {
            DockPaletteStore.color(picked[it / 4], it % 4, it / 4 == 1)
        })
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        fun dp(n: Int) = (n * resources.displayMetrics.density).roundToInt()
        val primary = ctx.getColorAttr(android.R.attr.textColorPrimary)
        val accent = Theme.resolveReadableThemeColor(ctx, Theme.getPrimaryColor(ctx), minimumContrast = 3.0)
        fun rounded(color: Int, radius: Int = 16, stroke: Int? = null) = GradientDrawable().apply {
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            stroke?.let { setStroke(dp(1), it) }
        }

        themeIndex = savedInstanceState?.getInt("theme")?.coerceIn(0, 1)
            ?: if (Theme.isBlackTheme(ctx) || Theme.usingNightMode(ctx)) 1 else 0
        role = savedInstanceState?.getInt("role")?.coerceIn(0, 3) ?: 0
        tab = savedInstanceState?.getInt("tab")?.coerceIn(0, 3) ?: 0
        picked = mutableListOf(DockPaletteStore.current(ctx, false), DockPaletteStore.current(ctx, true))
        savedInstanceState?.getIntArray("colors")?.takeIf { it.size == 8 }?.forEachIndexed { i, value ->
            val index = i / 4
            picked[index] = DockPaletteStore.withColor(picked[index], i % 4, value, index == 1)
        }
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val scroll = ScrollView(ctx).apply { addView(container); clipToPadding = false; isScrollbarFadingEnabled = false }
        val themeRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        container.addView(themeRow, LinearLayout.LayoutParams(-1, dp(48)))
        val themeChoices = listOf(R.string.dock_palette_light, R.string.dock_palette_dark).map { name ->
            TextView(ctx).apply {
                setText(name)
                textSize = 15f
                gravity = Gravity.CENTER
                isFocusable = true
                isClickable = true
                themeRow.addView(this, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    marginStart = dp(2); marginEnd = dp(2)
                })
            }
        }

        val preview = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            gravity = Gravity.CENTER
        }
        container.addView(preview, LinearLayout.LayoutParams(-1, dp(56)).apply {
            topMargin = dp(10); bottomMargin = dp(8)
        })
        data class PreviewItem(val root: LinearLayout, val icon: ImageView, val label: TextView)
        val previewItems = GlassPage.values().map { page ->
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                contentDescription = getString(page.label)
                isFocusable = true
                isClickable = true
            }
            val icon = ImageView(ctx).apply {
                setImageDrawable(AppCompatResources.getDrawable(ctx, page.icon)?.mutate())
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val label = TextView(ctx).apply {
                setText(page.label)
                textSize = 11f
                gravity = Gravity.CENTER
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END
                includeFontPadding = false
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            root.addView(icon, LinearLayout.LayoutParams(dp(19), dp(19)))
            root.addView(label, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
            preview.addView(root, LinearLayout.LayoutParams(0, -1, 1f).apply {
                marginStart = dp(1); marginEnd = dp(1)
            })
            PreviewItem(root, icon, label)
        }
        val roleNames = listOf(R.string.dock_palette_lens, R.string.dock_palette_selected,
            R.string.dock_palette_inactive, R.string.dock_palette_glass)
        val roleRows = List(2) {
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                container.addView(this, LinearLayout.LayoutParams(-1, -2))
            }
        }
        val roleViews = roleNames.mapIndexed { index, _ ->
            TextView(ctx).apply {
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(58)
                textSize = 12f
                setPadding(dp(6), dp(4), dp(6), dp(4))
                compoundDrawablePadding = dp(6)
                isFocusable = true
                isClickable = true
                roleRows[index / 2].addView(this, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginStart = dp(2); marginEnd = dp(2)
                })
            }
        }

        val hex = EditText(ctx).apply {
            hint = "#RRGGBB"
            contentDescription = getString(R.string.dock_palette_hex)
            textSize = 16f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(7))
            setSelectAllOnFocus(true)
        }
        container.addView(hex, LinearLayout.LayoutParams(-1, -2))
        val channelNames = listOf(R.string.dock_palette_red, R.string.dock_palette_green, R.string.dock_palette_blue)
        val channelColors = intArrayOf(0xFFD84C50.toInt(), 0xFF388D69.toInt(), 0xFF307CBF.toInt())
        val shifts = intArrayOf(16, 8, 0)
        val sliders = channelNames.mapIndexed { index, name ->
            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            val title = TextView(ctx).apply {
                setText(name)
                textSize = 13f
                setTextColor(primary)
            }
            row.addView(title, LinearLayout.LayoutParams(dp(52), -2))
            val slider = SeekBar(ctx).apply {
                max = 255
                contentDescription = getString(name)
                progressTintList = ColorStateList.valueOf(channelColors[index])
                thumbTintList = ColorStateList.valueOf(channelColors[index])
            }
            row.addView(slider, LinearLayout.LayoutParams(0, dp(40), 1f))
            container.addView(row, LinearLayout.LayoutParams(-1, -2))
            slider
        }
        val warning = TextView(ctx).apply {
            textSize = 12f
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        container.addView(warning, LinearLayout.LayoutParams(-1, -2))

        var syncing = false
        var valid = true
        var alert: AlertDialog? = null
        fun isDark() = themeIndex == 1
        fun render() {
            val palette = picked[themeIndex]
            val defaultSurface = if (isDark()) 0xFF152730.toInt() else 0xFFE9F1F0.toInt()
            val glass = palette.glassColor?.let { ColorUtils.blendARGB(defaultSurface, it, .72f) } ?: defaultSurface
            preview.background = rounded(glass, 30, if (isDark()) 0xFF638087.toInt() else Color.WHITE)
            previewItems.forEachIndexed { i, item ->
                val selected = tab == i
                item.root.isSelected = selected
                item.root.background = if (selected) rounded(palette.activeFill, 26) else null
                val ink = if (selected) palette.activeInk else palette.inactiveInk
                item.icon.imageTintList = ColorStateList.valueOf(ink)
                item.label.setTextColor(ink)
                item.label.paint.isFakeBoldText = selected
                item.label.invalidate()
            }
            themeChoices.forEachIndexed { i, view ->
                view.isSelected = themeIndex == i
                view.background = if (view.isSelected) rounded(ColorUtils.setAlphaComponent(accent, 30)) else null
                view.setTextColor(if (view.isSelected) accent else primary)
            }
            roleViews.forEachIndexed { i, view ->
                val color = DockPaletteStore.color(palette, i, isDark())
                val value = if (i == 3 && palette.glassColor == null) getString(R.string.dock_palette_default_glass)
                    else DockPaletteStore.hex(color)
                view.text = getString(roleNames[i]) + "\n" + value
                view.isSelected = role == i
                view.background = if (view.isSelected) rounded(ColorUtils.setAlphaComponent(accent, 24), 12) else null
                view.setTextColor(primary)
                val swatch = rounded(color, 9, ColorUtils.setAlphaComponent(primary, 70))
                swatch.setBounds(0, 0, dp(16), dp(16))
                view.setCompoundDrawablesRelative(swatch, null, null, null)
            }
            val selectedContrast = DockPaletteStore.contrast(palette.activeInk, palette.activeFill)
            val inactiveContrast = DockPaletteStore.contrast(palette.inactiveInk, glass)
            val low = minOf(selectedContrast, inactiveContrast) < 4.5
            warning.setTextColor(primary)
            warning.text = getString(if (low) R.string.dock_palette_contrast_low else R.string.dock_palette_contrast_ok,
                selectedContrast, inactiveContrast)
        }
        fun refreshEditor(writeHex: Boolean) {
            val value = DockPaletteStore.color(picked[themeIndex], role, isDark())
            syncing = true
            try {
                sliders.forEachIndexed { i, slider -> slider.progress = (value ushr shifts[i]) and 255 }
                if (writeHex) hex.setText(DockPaletteStore.hex(value))
                valid = true
                hex.error = null
                alert?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
            } finally { syncing = false }
            render()
        }
        fun updateColor(value: Int, writeHex: Boolean) {
            picked[themeIndex] = DockPaletteStore.withColor(picked[themeIndex], role, value, isDark())
            refreshEditor(writeHex)
        }
        themeChoices.forEachIndexed { i, view -> view.setOnClickListener { themeIndex = i; refreshEditor(true) } }
        roleViews.forEachIndexed { i, view -> view.setOnClickListener { role = i; refreshEditor(true) } }
        previewItems.forEachIndexed { i, view -> view.root.setOnClickListener { tab = i; render() } }
        sliders.forEach { slider ->
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    if (fromUser && !syncing) updateColor(Color.rgb(sliders[0].progress, sliders[1].progress, sliders[2].progress), true)
                }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (syncing) return
                val color = DockPaletteStore.parseHex(s.toString())
                if (color == null) {
                    valid = false
                    hex.error = getString(R.string.dock_palette_invalid_hex)
                    alert?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = false
                } else updateColor(color, false)
            }
        })
        refreshEditor(true)

        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dock_palette_title)
            .setView(scroll)
            .setPositiveButton(R.string.nemu_apply, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton(R.string.nemu_reset, null)
            .create()
        alert = dialog
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).apply {
                isEnabled = valid
                setOnClickListener {
                    if (valid) {
                        DockPaletteStore.save(ctx, picked[0], picked[1])
                        (activity as? MainActivity)?.refreshDockColors()
                        dialog.dismiss()
                    }
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                picked[0] = NodePresentation.tabPalette(false)
                picked[1] = NodePresentation.tabPalette(true)
                refreshEditor(true)
            }
        }
        return dialog
    }
}
