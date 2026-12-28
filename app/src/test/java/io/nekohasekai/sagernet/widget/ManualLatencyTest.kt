package io.nekohasekai.sagernet.widget

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class ManualLatencyTest {
    @Test fun connectionAndRefreshStayOnlineUntilEachExplicitClick() = runBlocking {
        var calls = 0
        val latency = ManualLatency(this, { 10L }, { ++calls * 15 }, {})
        repeat(4) { latency.refresh() }
        yield()
        assertEquals(0, calls)
        assertEquals(10L, latency.id)
        assertNull(latency.result)
        assertFalse(latency.testing)
        latency.click(10)
        assertTrue(latency.testing)
        yield()
        repeat(4) { latency.refresh() }
        yield()
        assertEquals(1, calls)
        assertEquals(15, latency.result)
        assertFalse(latency.testing)
        latency.click(10)
        yield()
        assertEquals(2, calls)
        assertEquals(30, latency.result)
    }

    @Test fun staleRowDisconnectedAndPendingSwitchCannotStartATest() = runBlocking {
        var current = 0L
        var calls = 0
        val latency = ManualLatency(this, { current }, { ++calls }, {})
        latency.refresh()
        latency.click(0)
        latency.click(10)
        current = 10
        latency.refresh()
        latency.click(22)
        current = 0
        latency.click(10) // the preference changed before the UI callback
        latency.refresh()
        current = 22
        latency.refresh()
        latency.click(10)
        yield()
        assertEquals(0, calls)
        assertNull(latency.result)
        assertFalse(latency.testing)
        latency.click(22)
        yield()
        assertEquals(1, calls)
        assertEquals(1, latency.result)
        current = 10
        latency.refresh()
        assertNull(latency.result)
        assertEquals(1, calls)
    }

    @Test fun duplicateConnectedDuringMeasurementDoesNotRestartOrEraseIt() = runBlocking {
        val gate = CompletableDeferred<Int>()
        var calls = 0
        val latency = ManualLatency(this, { 10L }, { calls++; gate.await() }, {})
        latency.refresh()
        latency.click(10)
        yield()
        repeat(3) { latency.refresh() }
        assertTrue(latency.testing)
        assertEquals(1, calls)
        gate.complete(0)
        yield()
        latency.refresh()
        assertEquals(0, latency.result)
        assertFalse(latency.testing)
        assertEquals(1, calls)
    }

    @Test fun lateResultsCannotReplaceNewerTapSwitchOrSameIdReconnect() = runBlocking {
        for (action in listOf("tap", "switch", "reconnect")) {
            var current = 10L
            var calls = 0
            val old = CompletableDeferred<Int>()
            val finished = CompletableDeferred<Unit>()
            var publications = 0
            val latency = ManualLatency(this, { current }, {
                if (++calls == 1) {
                    // Simulate a blocking service that returns after its coroutine was cancelled.
                    withContext(NonCancellable) { old.await().also { finished.complete(Unit) } }
                } else 17
            }, { publications++ })
            latency.refresh()
            latency.click(10)
            yield()
            if (action != "tap") {
                current = if (action == "switch") 22L else 0L
                latency.refresh()
                assertFalse(latency.testing)
                assertNull(latency.result)
                if (action == "reconnect") {
                    current = 10L
                    latency.refresh()
                }
            }
            latency.click(current)
            yield()
            val before = publications
            old.complete(933)
            finished.await()
            yield()
            assertEquals(action, before, publications)
            assertEquals(action, 17, latency.result)
            assertEquals(action, 2, calls)
            assertFalse(latency.testing)
        }
    }

    @Test fun changedProfileBeforeCallbackDropsResultEvenBeforeRefresh() = runBlocking {
        var current = 10L
        val gate = CompletableDeferred<Int>()
        val latency = ManualLatency(this, { current }, { gate.await() }, {})
        latency.refresh()
        latency.click(10)
        yield()
        current = 22
        gate.complete(933)
        yield()
        assertEquals(22L, latency.id)
        assertNull(latency.result)
        assertFalse(latency.testing)
    }

    @Test fun failureIsStableUntilAnotherClickAndResetOnDisconnect() = runBlocking {
        var current = 10L
        var calls = 0
        val latency = ManualLatency(this, { current }, {
            if (++calls == 1) error("unavailable")
            19
        }, {})
        latency.refresh()
        latency.click(current)
        yield()
        latency.refresh()
        assertEquals(-1, latency.result)
        assertEquals(1, calls)
        latency.click(current)
        yield()
        assertEquals(19, latency.result)
        current = 0
        latency.refresh()
        assertEquals(0L, latency.id)
        assertNull(latency.result)
        assertEquals(2, calls)
    }
}
