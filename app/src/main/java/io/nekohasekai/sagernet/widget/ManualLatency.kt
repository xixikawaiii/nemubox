package io.nekohasekai.sagernet.widget

import io.nekohasekai.sagernet.ui.NodePresentation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Main-thread state for one connected row. A disconnected or pending switch has no row. */
internal class ManualLatency(
    private val scope: CoroutineScope,
    private val currentId: () -> Long,
    private val measure: suspend () -> Int,
    private val publish: () -> Unit,
) {
    var id = 0L
        private set
    private var request: Job? = null
    val testing get() = request != null
    var result: Int? = null
        private set

    fun refresh() {
        val nextId = currentId()
        if (!NodePresentation.keepConnectedMeasurement(id > 0, id, nextId)) {
            request?.cancel()
            request = null
            result = null
            id = nextId
        }
        publish()
    }

    fun click(rowId: Long) {
        if (rowId <= 0 || rowId != id || rowId != currentId()) return
        request?.cancel()
        result = null
        // Register before starting: even an immediate failure must clear the correct request.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val latency = try {
                measure()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                -1
            }
            // A blocking service call can outlive cancellation, even across a reconnect to the same id.
            if (!isActive || request !== coroutineContext[Job]) return@launch
            request = null
            if (currentId() != rowId) {
                refresh()
                return@launch
            }
            result = latency
            publish()
        }
        request = job
        publish()
        job.start()
    }
}
