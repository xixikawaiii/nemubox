package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.fmt.appendGroupFrontAndLandingHops
import io.nekohasekai.sagernet.fmt.socks.SOCKSBean
import io.nekohasekai.sagernet.ktx.byteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

class GroupFrontProxyPersistenceTest {

    private fun sourceFile(relative: String): File {
        val candidates = listOf(
            File(relative),
            File("app", relative),
            File("../app", relative),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("Source file not found for relative path: $relative")
    }

    private fun socksEntity(id: Long, name: String): ProxyEntity {
        return ProxyEntity(
            id = id,
            groupId = 10L,
            type = ProxyEntity.TYPE_SOCKS,
            socksBean = SOCKSBean().apply {
                initializeDefaultValues()
                this.name = name
                serverAddress = "198.51.100.$id"
                serverPort = 1080
            },
        )
    }

    @Test
    fun standardGroupSettingsPersistSelectedFrontAndLanding() {
        val text = sourceFile("src/main/java/io/nekohasekai/sagernet/ui/GroupSettingsActivity.kt").readText()
        assertTrue(text.contains("if (frontProxy > 0L) 3 else 0"))
        assertTrue(text.contains("if (landingProxy > 0L) 3 else 0"))
        assertTrue(text.contains("DataStore.frontProxyTmp == 3 && DataStore.frontProxy > 0L"))
        assertTrue(text.contains("DataStore.landingProxyTmp == 3 && DataStore.landingProxy > 0L"))
        val front = text.substringAfter("val selectProfileForAddFront").substringBefore("val selectProfileForAddLanding")
        val landing = text.substringAfter("val selectProfileForAddLanding")
        assertTrue(front.contains("DataStore.frontProxy = profile.id"))
        assertTrue(front.contains("DataStore.dirty = true"))
        assertTrue(landing.contains("DataStore.landingProxy = profile.id"))
        assertTrue(landing.contains("DataStore.dirty = true"))
        assertTrue(text.contains("GroupManager.updateGroup(entity.apply { serialize() })"))
    }

    @Test
    fun proxyGroupKryoRoundTripPreservesFrontLandingAndReadsLegacyV0() {
        val original = ProxyGroup(
            id = 7L,
            userOrder = 3L,
            ungrouped = false,
            name = "SOCKS Front Group",
            type = GroupType.BASIC,
            order = GroupOrder.BY_NAME,
            isSelector = true,
            frontProxy = 42L,
            landingProxy = 99L,
        )

        val baos = ByteArrayOutputStream()
        val out = baos.byteBuffer()
        original.serializeToBuffer(out)
        out.flush()

        val restored = ProxyGroup()
        restored.deserializeFromBuffer(ByteArrayInputStream(baos.toByteArray()).byteBuffer())

        assertEquals(7L, restored.id)
        assertEquals(3L, restored.userOrder)
        assertFalse(restored.ungrouped)
        assertEquals("SOCKS Front Group", restored.name)
        assertEquals(GroupType.BASIC, restored.type)
        assertEquals(GroupOrder.BY_NAME, restored.order)
        assertTrue(restored.isSelector)
        assertEquals(42L, restored.frontProxy)
        assertEquals(99L, restored.landingProxy)

        // Legacy v0 payload must remain readable with safe defaults.
        val legacyBaos = ByteArrayOutputStream()
        val legacyOut = legacyBaos.byteBuffer()
        legacyOut.writeInt(0)
        legacyOut.writeLong(11L)
        legacyOut.writeLong(2L)
        legacyOut.writeBoolean(false)
        legacyOut.writeString("Legacy Group")
        legacyOut.writeInt(GroupType.BASIC)
        legacyOut.writeInt(GroupOrder.ORIGIN)
        legacyOut.flush()

        val legacyRestored = ProxyGroup()
        legacyRestored.deserializeFromBuffer(ByteArrayInputStream(legacyBaos.toByteArray()).byteBuffer())
        assertEquals(11L, legacyRestored.id)
        assertEquals("Legacy Group", legacyRestored.name)
        assertEquals(GroupOrder.ORIGIN, legacyRestored.order)
        assertFalse(legacyRestored.isSelector)
        assertEquals(-1L, legacyRestored.frontProxy)
        assertEquals(-1L, legacyRestored.landingProxy)
    }

    @Test
    fun configurationFragmentReloadsFreshGroupBeforeUpdatingSortOrder() {
        val text = sourceFile("src/main/java/io/nekohasekai/sagernet/ui/ConfigurationFragment.kt")
            .readText()
            .replace("\r\n", "\n")

        assertFalse(
            "reorder start must not update DB with stale currentFrag.proxyGroup",
            text.contains("GroupManager.updateGroup(currentFrag.proxyGroup)"),
        )
        assertFalse(
            "sort menu must not update DB with stale proxyGroup",
            text.contains("GroupManager.updateGroup(proxyGroup)"),
        )
    }

    @Test
    fun appendGroupFrontAndLandingHopsSkipsSelfLoopAndChainCycle() {
        val socksFront = socksEntity(10L, "SOCKS5 Front")
        val target = socksEntity(20L, "Target Node")
        val landing = socksEntity(30L, "Landing Node")

        val normalChain = appendGroupFrontAndLandingHops(
            hops = mutableListOf(target),
            frontProxy = socksFront,
            landingProxy = landing,
        )
        assertEquals(listOf(30L, 20L, 10L), normalChain.map { it.id })

        val selfFront = appendGroupFrontAndLandingHops(
            hops = mutableListOf(socksFront),
            frontProxy = socksFront,
            landingProxy = null,
        )
        assertEquals(listOf(10L), selfFront.map { it.id })

        val duplicateInChain = appendGroupFrontAndLandingHops(
            hops = mutableListOf(target, socksFront),
            frontProxy = socksFront,
            landingProxy = null,
        )
        assertEquals(listOf(20L, 10L), duplicateInChain.map { it.id })

        val sameFrontAndLanding = appendGroupFrontAndLandingHops(
            hops = mutableListOf(target),
            frontProxy = socksFront,
            landingProxy = socksFront,
        )
        assertEquals(listOf(20L, 10L), sameFrontAndLanding.map { it.id })
    }
}
