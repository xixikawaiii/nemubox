package io.nekohasekai.sagernet.widget

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.format.Formatter
import android.view.View
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.LiveData
import androidx.lifecycle.lifecycleScope
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ui.MainActivity
import io.nekohasekai.sagernet.ui.NodePresentation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Presentation only: standard connected-profile state, URL latency and traffic callback. */
internal class NodeStats(private val context: Context) {
    data class Details(val id: Long, val status: CharSequence, val ip: CharSequence, val up: String, val down: String)
    private val live = MutableLiveData<Details?>()
    val details: LiveData<Details?> get() = live
    private var state = BaseService.State.Idle
    private var id = 0L
    private var status: CharSequence = ""
    private var up = ""
    private var down = ""
    private var test: Job? = null
    private var tested = false
    private val handler = Handler(Looper.getMainLooper())
    private fun ui(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else handler.post { action() }
    }
    private fun publish() {
        live.value = if (state == BaseService.State.Connected && id > 0 && id == DataStore.currentProfile)
            Details(id, status, "", up, down) else null
    }
    fun showNode(profileId: Long) = ui {
        if (id != profileId) {
            test?.cancel()
            tested = false
            id = profileId
            status = context.getString(R.string.connecting)
            up = ""
            down = ""
        }
        publish()
    }
    fun bindActions(row: View) {
        row.setOnClickListener {
            if (DataStore.hapticFeedback) it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            testConnection()
        }
        row.setOnLongClickListener {
            if (DataStore.hapticFeedback) it.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            testConnection()
            true
        }
    }
    fun resetAutoTestBackoff() { tested = false }
    fun resetForPendingSwitch() = ui {
        test?.cancel()
        tested = false
        status = context.getString(R.string.connecting)
        up = ""
        down = ""
        publish()
    }
    fun refreshDisplay() = ui {
        if (DataStore.serviceState.connected) {
            changeState(BaseService.State.Connected)
        } else publish()
    }
    fun changeState(value: BaseService.State) = ui {
        val previousState = state
        state = value
        if (value.connected) {
            val nextId = DataStore.currentProfile.takeIf { it > 0 } ?: DataStore.selectedProxy
            val preserveMeasurement = NodePresentation.keepConnectedMeasurement(previousState.connected, id, nextId)
            showNode(nextId)
            // A resume or duplicate Connected callback must not erase the completed URL test.
            // A new connection or a different profile still receives its own measurement.
            if (!preserveMeasurement) status = context.getString(R.string.glass_online)
            publish()
            testConnection(silent = true)
        } else {
            test?.cancel()
            tested = false
            up = ""
            down = ""
            publish()
        }
    }
    fun updateSpeed(txRate: Long, rxRate: Long) = ui {
        up = "↑ " + context.getString(R.string.speed, Formatter.formatFileSize(context, txRate))
        down = "↓ " + context.getString(R.string.speed, Formatter.formatFileSize(context, rxRate))
        publish()
    }
    fun testConnection(silent: Boolean = false) = ui {
        val activity = context as? MainActivity ?: return@ui
        if (!DataStore.serviceState.connected || !state.connected) return@ui
        if (silent && (tested || test?.isActive == true)) return@ui
        test?.cancel()
        val currentId = id
        status = context.getString(R.string.connection_test_testing)
        publish()
        test = activity.lifecycleScope.launch {
            val latency = withContext(Dispatchers.IO) { runCatching { activity.urlTest() }.getOrNull() }
            if (currentId == id && state.connected) {
                tested = true
                status = if (latency != null && latency >= 0) "$latency ms" else context.getString(R.string.unavailable)
                publish()
            }
        }
    }
}
