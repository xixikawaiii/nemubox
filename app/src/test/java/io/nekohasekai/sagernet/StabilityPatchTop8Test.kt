package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.database.RuleEntity
import io.nekohasekai.sagernet.ui.reorderRuleItems
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StabilityPatchTop8Test {

    private fun sourceFile(relative: String): File {
        return sequenceOf(File(relative), File("app", relative), File("../app", relative))
            .firstOrNull { it.exists() } ?: File(relative)
    }

    @Test
    fun reorderRuleItems_movesUpAndDownPreservingMonotonicUserOrder() {
        val a = RuleEntity(id = 1L, name = "A", userOrder = 10L)
        val b = RuleEntity(id = 2L, name = "B", userOrder = 20L)
        val c = RuleEntity(id = 3L, name = "C", userOrder = 30L)
        val d = RuleEntity(id = 4L, name = "D", userOrder = 40L)
        val list = mutableListOf(a, b, c, d)

        // Move adapter pos 1 (A) down to pos 3 (after C) -> [B, C, A, D] with orders [10, 20, 30, 40]
        val downChanged = reorderRuleItems(list, from = 1, to = 3)
        assertEquals(listOf(1L, 2L, 3L, 4L).let { listOf(2L, 3L, 1L, 4L) }, list.map { it.id })
        assertEquals(listOf(10L, 20L, 30L, 40L), list.map { it.userOrder })
        assertEquals(3, downChanged.size)

        // Move adapter pos 3 (A) back up to pos 1 -> [A, B, C, D] with orders [10, 20, 30, 40]
        val upChanged = reorderRuleItems(list, from = 3, to = 1)
        assertEquals(listOf(1L, 2L, 3L, 4L), list.map { it.id })
        assertEquals(listOf(10L, 20L, 30L, 40L), list.map { it.userOrder })
        assertEquals(3, upChanged.size)

        // Adjacent upward move: pos 4 (D) -> pos 3 -> [A, B, D, C]
        reorderRuleItems(list, from = 4, to = 3)
        assertEquals(listOf(1L, 2L, 4L, 3L), list.map { it.id })
        assertEquals(listOf(10L, 20L, 30L, 40L), list.map { it.userOrder })

        // No-op & header/out-of-bounds guards
        assertTrue(reorderRuleItems(list, from = 2, to = 2).isEmpty())
        assertTrue(reorderRuleItems(list, from = 0, to = 2).isEmpty())
        assertTrue(reorderRuleItems(list, from = 5, to = 1).isEmpty())
    }


}
