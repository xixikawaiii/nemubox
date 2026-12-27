package io.nekohasekai.sagernet.ui

import org.junit.Assert.*
import org.junit.Test

class TabLensTest {
    private fun row(width: Int = 268, rtl: Boolean = false) = TabLens(8f).apply {
        resize(4)
        for (i in 0..3) {
            val slot = if (rtl) 3 - i else i
            slot(i, 3 + (width - 4) * slot / 4, 1 + (width - 4) * (slot + 1) / 4)
        }
    }

    @Test fun previewCrossesTwoItemsAndCommitsOnlyOnce() {
        val lens = row()
        val calls = mutableListOf<Int>()
        val click: (Int) -> Unit = {
            assertFalse(lens.tracking)
            calls.add(it)
            lens.release(120f, 26f, 52) { fail("reentrant release") }
        }
        assertTrue(lens.press(35f, 26f))
        for (x in 35..233) lens.move(x.toFloat(), 26f, 52)
        assertTrue(lens.dragging)
        assertTrue(calls.isEmpty())
        lens.release(231f, 26f, 52, click)
        lens.release(231f, 26f, 52, click)
        assertEquals(listOf(3), calls)
        assertFalse(lens.dragging)
    }

    @Test fun tapKeepsOriginalSlotButFastSwipeUsesUpCoordinate() {
        val lens = row()
        val calls = mutableListOf<Int>()
        lens.press(67f, 4f)
        lens.release(70f, 6f, 52) { calls.add(it) }
        lens.press(65f, 24f)
        lens.release(170f, 22f, 52) { calls.add(it) }
        assertEquals(listOf(0, 2), calls)
    }

    @Test fun cancelAndVerticalEscapeNeverCommitEvenAfterReentry() {
        val lens = row()
        for (kind in 0..4) {
            lens.press(35f, 24f)
            when (kind) {
                0 -> lens.cancel()
                1 -> lens.move(37f, 39f, 52)
                2 -> { lens.move(137f, 24f, 52); lens.move(140f, -10f, 52) }
                3 -> lens.move(137f, 66f, 52)
                else -> lens.resize(4)
            }
            lens.move(167f, 24f, 52)
            lens.release(167f, 24f, 52) { fail("cancelled gesture committed") }
            assertFalse(lens.tracking)
        }
        lens.press(35f, 24f)
        lens.release(35f, 24f, 52) { assertEquals(0, it) }
    }

    @Test fun movingMaskStraddlesSlotsAndShrinksBackToExactMeasuredBounds() {
        val lens = row()
        lens.position(134f, 1f, 268, 52, 48)
        assertEquals(134f, lens.x, .001f)
        assertEquals(57.2f, lens.halfHeight * 2, .01f)
        assertTrue(lens.overlaps(69, 133))
        assertTrue(lens.overlaps(135, 199))
        assertFalse(lens.overlaps(3, 67))
        assertFalse(lens.overlaps(201, 265))
        lens.position(136.5f, 1f, 268, 52, 48)
        assertEquals(136.5f, lens.x, .001f)
        lens.position(lens.center(2), 0f, 268, 52, 48)
        assertEquals(135f, lens.x - lens.halfWidth, .001f)
        assertEquals(199f, lens.x + lens.halfWidth, .001f)
        assertEquals(24f, lens.halfHeight, .001f)
        assertFalse(lens.overlaps(69, 133))
        assertTrue(TabLens.SETTLE_MS in 250L..320L)
    }

    @Test fun rtlAndUnevenWidthsUsePhysicalCentersAndClampToEdges() {
        for (width in listOf(158, 206, 269, 293, 420, 1081)) {
            for (rtl in listOf(false, true)) {
                val lens = row(width, rtl)
                for (i in 0..3) assertEquals(i, lens.nearest(lens.center(i)))
                val calls = mutableListOf<Int>()
                for (x in listOf(-300f, width + 300f)) {
                    lens.press(width / 2f, 22f)
                    lens.move(x, 22f, 52)
                    lens.position(x, 1f, width, 52, 48)
                    assertTrue(lens.x >= lens.halfWidth)
                    assertTrue(lens.x + lens.halfWidth <= width + .01f)
                    lens.release(x, 22f, 52) { calls.add(it) }
                }
                assertEquals(if (rtl) listOf(3, 0) else listOf(0, 3), calls)
            }
        }
    }

    @Test fun invalidSlotsAndLostPointerAreSafe() {
        val lens = TabLens(8f)
        assertFalse(lens.press(3f, 3f))
        lens.resize(1)
        lens.slot(0, 1, 1)
        assertFalse(lens.press(1f, 3f))
        lens.slot(0, 0, 42)
        lens.press(20f, 20f)
        lens.release(Float.NaN, 10f, 52) { fail() }
        lens.position(20f, 1f, 0, 52, 48)
        assertEquals(0f, lens.halfWidth, 0f)
    }
}
