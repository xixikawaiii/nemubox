package io.nekohasekai.sagernet.ui

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.LinearLayoutManager

/** Remember the preference rather than assuming optional rows keep their positions. */
class SettingsPositions(private val state: SavedStateHandle) : ViewModel() {
    fun track(screen: PreferenceFragmentCompat) {
        val key = screen.javaClass.name
        val list = screen.listView
        val layout = list.layoutManager as? LinearLayoutManager ?: return
        screen.viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onPause(owner: LifecycleOwner) {
                val index = layout.findFirstVisibleItemPosition()
                val row = layout.findViewByPosition(index) ?: return
                val adapter = list.adapter as? PreferenceGroupAdapter ?: return
                if (index !in 0 until adapter.itemCount) return
                state[key] = intArrayOf(index, layout.getDecoratedTop(row) - list.paddingTop)
                state[key + ".row"] = adapter.getItem(index)?.key
            }

            override fun onResume(owner: LifecycleOwner) {
                val position = state.get<IntArray>(key) ?: return
                list.post {
                    if (screen.view == null || !list.isAttachedToWindow) return@post
                    val adapter = list.adapter as? PreferenceGroupAdapter ?: return@post
                    if (adapter.itemCount == 0) return@post
                    val match = state.get<String>(key + ".row")?.let { adapter.getPreferenceAdapterPosition(it) }
                    layout.scrollToPositionWithOffset(
                        match?.takeIf { it >= 0 } ?: position[0].coerceIn(0, adapter.itemCount - 1),
                        position[1]
                    )
                }
            }
        })
    }

    companion object {
        fun attach(screen: PreferenceFragmentCompat) {
            ViewModelProvider(screen.requireActivity())[SettingsPositions::class.java].track(screen)
        }
    }
}
