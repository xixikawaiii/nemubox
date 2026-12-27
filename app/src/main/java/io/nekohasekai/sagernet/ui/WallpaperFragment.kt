package io.nekohasekai.sagernet.ui

import android.content.ActivityNotFoundException
import android.graphics.Outline
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.widget.ListListener
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class WallpaperFragment : ToolbarFragment(R.layout.layout_glass_page) {
    private var editing = GlassPage.NODES
    private var pending = GlassPage.NODES
    private var busy = false
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val root = view ?: return@registerForActivityResult
        if (uri == null) return@registerForActivityResult
        val target = pending
        val app = requireContext().applicationContext
        busy = true
        refresh(root)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                PageWallpapers.install(app, target, uri)
                if (isAdded) {
                    Toast.makeText(app, R.string.glass_saved, Toast.LENGTH_SHORT).show()
                    if (target == GlassPage.SETTINGS) reloadCanvas()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                showError()
            } catch (_: OutOfMemoryError) {
                showError()
            } finally {
                busy = false
                if (view === root && isAdded) refresh(root)
            }
        }
    }

    private fun reloadCanvas() {
        val main = activity as? MainActivity ?: return
        main.binding.pageBackdrop.show(GlassPage.SETTINGS, main)
    }
    private fun showError() {
        context?.let { Toast.makeText(it, R.string.glass_error, Toast.LENGTH_LONG).show() }
    }
    override fun onSaveInstanceState(out: Bundle) {
        out.putInt("editor", editing.ordinal)
        out.putInt("pending", pending.ordinal)
        super.onSaveInstanceState(out)
    }

    override fun onViewCreated(view: View, state: Bundle?) {
        super.onViewCreated(view, state)
        ViewCompat.setOnApplyWindowInsetsListener(view, ListListener)
        toolbar.setTitle(R.string.glass_wallpaper)
        editing = GlassPage.values().getOrNull(state?.getInt("editor") ?: 0) ?: GlassPage.NODES
        pending = GlassPage.values().getOrNull(state?.getInt("pending") ?: 0) ?: editing
        val tabs = view.findViewById<LinearLayout>(R.id.paper_tabs)
        tabs.background = GlassPanel(tabs, 30)
        GlassPage.values().forEach { page ->
            tabs.addView(TextView(requireContext()).apply {
                gravity = Gravity.CENTER
                textSize = 13f
                isFocusable = true
                setText(page.label)
                setOnClickListener {
                    editing = page
                    refresh(view)
                }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
        val preview = view.findViewById<PageBackdrop>(R.id.paper_preview)
        val metrics = resources.displayMetrics
        if (metrics.widthPixels > metrics.heightPixels) {
            preview.layoutParams = preview.layoutParams.apply { width = view.dip(288); height = view.dip(150) }
        }
        preview.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                outline.setRoundRect(0, 0, v.width, v.height, v.dip(24).toFloat())
            }
        }
        preview.clipToOutline = true
        preview.onLoadFailed = { showError() }
        view.findViewById<View>(R.id.paper_choose).setOnClickListener {
            pending = editing
            try { choose.launch(arrayOf("image/*")) }
            catch (_: ActivityNotFoundException) { showError() }
        }
        view.findViewById<View>(R.id.paper_reset).setOnClickListener {
            if (!PageWallpapers.reset(requireContext(), editing)) showError()
            if (editing == GlassPage.SETTINGS) reloadCanvas()
            refresh(view)
        }
        refresh(view)
    }

    private fun refresh(root: View) {
        val tabs = root.findViewById<LinearLayout>(R.id.paper_tabs)
        for (i in 0 until tabs.childCount) {
            val item = tabs.getChildAt(i)
            item.isSelected = editing.ordinal == i
            item.background = if (item.isSelected) GlassPanel(item, 25, active = true) else null
            item.isEnabled = !busy
        }
        val preview = root.findViewById<PageBackdrop>(R.id.paper_preview)
        preview.show(editing, viewLifecycleOwner)
        preview.contentDescription = getString(editing.label)
        root.findViewById<Button>(R.id.paper_choose).apply {
            isEnabled = !busy
            setText(if (busy) R.string.glass_loading else R.string.glass_choose)
        }
        root.findViewById<View>(R.id.paper_reset).isEnabled =
            !busy && PageWallpapers.exists(requireContext(), editing)
    }
}
