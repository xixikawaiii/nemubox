package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.database.ProxyEntity
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class FavoriteNodesTest {
    @Test fun longPressTogglesOnlyOneIdentity() {
        val index = mutableSetOf("10:5")
        val key = FavoriteNodes.key(ProxyEntity(id = 5L, groupId = 11L))
        assertTrue(FavoriteNodes.toggleKey(index, key))
        assertEquals(setOf("10:5", "11:5"), index)
        assertFalse(FavoriteNodes.toggleKey(index, key))
        assertEquals(setOf("10:5"), index)
    }

    @Test fun importRejectsUnrelatedMissingOrDuplicateRows() {
        val profiles = listOf(ProxyEntity(id = 5L, groupId = 10L), ProxyEntity(id = 7L, groupId = 11L))
        val incoming = JSONArray(listOf("10:5", "11:7", "10:5", "11:5", "10:6", "invalid"))
        assertEquals(setOf("10:5", "11:7"), FavoriteNodes.restoredKeys(profiles, incoming))
        assertTrue(FavoriteNodes.restoredKeys(profiles, null).isEmpty())
    }
}
