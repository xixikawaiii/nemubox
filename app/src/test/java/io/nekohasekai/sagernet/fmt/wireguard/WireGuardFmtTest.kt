package io.nekohasekai.sagernet.fmt.wireguard

import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.fmt.KryoConverters
import moe.matsuri.nb4a.utils.JavaUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class WireGuardFmtTest {

    @Test
    fun wireGuardIsAnOutboundWithLegacyKeys() {
        val outbound = buildSingBoxOutboundWireguardBean(completeBean("[0, 1, 2]"))
        assertEquals("wireguard", outbound.type)
        assertEquals(51820, outbound.server_port)
        assertEquals(listOf("10.0.0.2/32", "fd00::2/128"), outbound.local_address)
        assertEquals(TEST_PUBLIC_KEY, outbound.peer_public_key)
        assertEquals("AAEC", outbound.reserved)
    }

    @Test
    fun genReservedConvertsThreeByteListFormsToBase64() {
        assertEquals("AAEC", genReserved("[0, 1, 2]"))
        assertEquals("AAEC", genReserved("0,\n1 2"))
    }

    @Test
    fun genReservedPreservesExistingBase64() {
        assertEquals("AAEC", genReserved("AAEC"))
    }

    @Test
    fun wireGuardBeanDeserializesVersionTwoWithNewFieldsDefaulted() {
        val bean = KryoConverters.deserialize(WireGuardBean(), versionTwoFixture())

        assertEquals("198.51.100.10", bean.serverAddress)
        assertEquals(51820, bean.serverPort)
        assertEquals("10.0.0.2/32", bean.localAddress)
        assertTrue(TEST_PRIVATE_KEY == bean.privateKey)
        assertEquals(TEST_PUBLIC_KEY, bean.peerPublicKey)
        assertTrue(TEST_PRE_SHARED_KEY == bean.peerPreSharedKey)
        assertEquals(1380, bean.mtu)
        assertEquals("AAEC", bean.reserved)

        val resaved = KryoConverters.deserialize(
            WireGuardBean(),
            KryoConverters.serialize(bean)
        )
        assertEquals("10.0.0.2/32", resaved.localAddress)
        assertTrue(TEST_PRIVATE_KEY == resaved.privateKey)
        assertEquals(TEST_PUBLIC_KEY, resaved.peerPublicKey)
        assertTrue(TEST_PRE_SHARED_KEY == resaved.peerPreSharedKey)
        assertEquals(1380, resaved.mtu)
        assertEquals("AAEC", resaved.reserved)
    }

    @Test
    fun normalProfileFromPreviousReleaseRetainsNameKeysAndSettings() {
        val normal = KryoConverters.deserialize(WireGuardBean(), versionFiveFixture(false))
        assertFalse(normal.unsupportedStoredFormat)
        assertTrue(io.nekohasekai.sagernet.fmt.importableProfile(normal))
        assertEquals("saved-wireguard", normal.name)
        assertEquals(TEST_PRIVATE_KEY, normal.privateKey)
        assertEquals(TEST_PUBLIC_KEY, normal.peerPublicKey)
        val resaved = KryoConverters.deserialize(WireGuardBean(), KryoConverters.serialize(normal))
        assertEquals(normal.name, resaved.name)
        assertEquals(normal.peerPublicKey, resaved.peerPublicKey)
        assertFalse(resaved.unsupportedStoredFormat)
    }

    @Test
    fun removedExtensionCannotBeImportedAsOrdinaryWireGuard() {
        val rejected = KryoConverters.deserialize(WireGuardBean(), versionFiveFixture(true))
        assertTrue(rejected.unsupportedStoredFormat)
        assertFalse(io.nekohasekai.sagernet.fmt.importableProfile(rejected))

    }

    private fun versionFiveFixture(retired: Boolean): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = ByteBufferOutput(bytes)
        output.writeInt(5)
        output.writeString("198.51.100.10")
        output.writeInt(51820)
        output.writeString("10.0.0.2/32")
        output.writeString(TEST_PRIVATE_KEY)
        output.writeString(TEST_PUBLIC_KEY)
        output.writeString(TEST_PRE_SHARED_KEY)
        output.writeInt(1380)
        output.writeString("AAEC")
        output.writeInt(51821)
        output.writeInt(25)
        repeat(5) { output.writeInt(0) }
        repeat(4) { output.writeLong(0L) }
        output.writeBoolean(retired)
        output.writeString("")
        output.writeInt(0)
        output.writeInt(1)
        output.writeString("saved-wireguard")
        output.writeString("")
        output.writeString("")
        output.flush()
        output.close()
        return bytes.toByteArray()
    }

    private fun completeBean(reservedValue: String) = WireGuardBean().apply {
        serverAddress = "198.51.100.10"
        serverPort = 51820
        localAddress = "10.0.0.2/32, fd00::2/128"
        privateKey = TEST_PRIVATE_KEY
        peerPublicKey = TEST_PUBLIC_KEY
        peerPreSharedKey = TEST_PRE_SHARED_KEY
        mtu = 1380
        reserved = reservedValue
    }

    private fun versionTwoFixture(): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = ByteBufferOutput(bytes)

        // WireGuardBean v2 payload. This deliberately does not call the current serializer.
        output.writeInt(2)
        output.writeString("198.51.100.10")
        output.writeInt(51820)
        output.writeString("10.0.0.2/32")
        output.writeString(TEST_PRIVATE_KEY)
        output.writeString(TEST_PUBLIC_KEY)
        output.writeString(TEST_PRE_SHARED_KEY)
        output.writeInt(1380)
        output.writeString("AAEC")

        // AbstractBean extra payload.
        output.writeInt(1)
        output.writeString("legacy-wireguard-test")
        output.writeString("")
        output.writeString("")
        output.flush()
        output.close()
        return bytes.toByteArray()
    }

    private companion object {
        // Deliberately invalid-for-production, deterministic fixture material.
        const val TEST_PRIVATE_KEY = "ndui8kwM72Mx+5DDXNLxeKbwwjcwcaf7Q++922NyZUQ="
        const val TEST_PUBLIC_KEY = "cXaBrNvHp0CLXcqfMwy+YHlZb0uyooPr0yFT+lb2StM="
        const val TEST_SECOND_PUBLIC_KEY = "q/0GOrDRXzLLLUXGQ2ldVy+haS+ES+t68V/EAnJPabU="
        const val TEST_PRE_SHARED_KEY = "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC="
    }
}
