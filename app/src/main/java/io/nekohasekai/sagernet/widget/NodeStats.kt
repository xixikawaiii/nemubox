package io.nekohasekai.sagernet.widget

import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.View
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.LiveData
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ui.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Presentation only: standard connected-profile state, URL latency and traffic callback. */
internal class NodeStats(private val context: MainActivity) {
    data class Details(val id: Long, val status: CharSequence, val ip: CharSequence, val up: String, val down: String)
    private val live = MutableLiveData<Details?>()
    val details: LiveData<Details?> get() = live
    private var speedProfile = 0L
    private var up = ""
    private var down = ""
    private val latency = ManualLatency(
        scope = context.lifecycleScope,
        currentId = {
            if (!DataStore.serviceState.connected) 0L else {
                val current = DataStore.currentProfile
                if (current > 0 && current == DataStore.selectedProxy) current else 0L
            }
        },
        measure = { withContext(Dispatchers.IO) { context.urlTest() } },
        publish = ::publish,
    )
    private val handler = Handler(Looper.getMainLooper())
    private fun ui(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post { action() }
    }
    private fun publish() {
        val id = latency.id
        if (speedProfile != id) {
            speedProfile = id
            up = ""
            down = ""
        }
        if (id <= 0 || !DataStore.serviceState.connected || id != DataStore.currentProfile) {
            live.value = null
            return
        }
        val ms = latency.result
        val status = when {
            latency.testing -> context.getString(R.string.connection_test_testing)
            ms == null -> context.getString(R.string.glass_online)
            ms < 0 -> context.getString(R.string.unavailable)
            else -> "$ms ms"
        }
        live.value = Details(id, status, "", up, down)
    }

    fun bindActions(row: View, profileId: () -> Long) {
        row.setOnClickListener {
            if (DataStore.hapticFeedback) it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            latency.click(profileId())
        }
    }

    fun refreshDisplay() = ui { latency.refresh() }

    fun updateSpeed(txRate: Long, rxRate: Long) = ui {
        up = "↑ " + context.getString(R.string.speed, Formatter.formatFileSize(context, txRate))
        down = "↓ " + context.getString(R.string.speed, Formatter.formatFileSize(context, rxRate))
        publish()
    }
}
