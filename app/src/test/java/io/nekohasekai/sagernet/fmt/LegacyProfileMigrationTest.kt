package io.nekohasekai.sagernet.fmt

import com.esotericsoftware.kryo.io.ByteBufferOutput
import io.nekohasekai.sagernet.fmt.shadowsocks.ShadowsocksBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import io.nekohasekai.sagernet.fmt.v2ray.VMessBean
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class LegacyProfileMigrationTest {
    private fun fixture(version: Int, body: ByteBufferOutput.() -> Unit): ByteArray {
        val bytes = ByteArrayOutputStream()
        val out = ByteBufferOutput(bytes)
        out.writeInt(version)
        out.writeString("example.com")
        out.writeInt(443)
        out.body()
        out.writeInt(1)
        out.writeString("saved-node")
        out.writeString("")
        out.writeString("")
        out.flush()
        out.close()
        return bytes.toByteArray()
    }

    @Test fun ssFrom113PreservesStandardFieldsAndName() {
        val old = fixture(5) {
            writeString("aes-256-gcm"); writeString("test-password"); writeString("")
            writeBoolean(true)
            writeBoolean(false); writeBoolean(false); writeInt(0); writeInt(8)
            writeInt(0); writeInt(4); writeInt(4)
            writeBoolean(false); writeInt(100); writeInt(100)
        }
        val bean = KryoConverters.deserialize(ShadowsocksBean(), old)
        assertEquals("saved-node", bean.name)
        assertEquals("example.com", bean.serverAddress)
        assertEquals("aes-256-gcm", bean.method)
        assertEquals("test-password", bean.password)
        assertTrue(bean.sUoT)
        val next = KryoConverters.deserialize(ShadowsocksBean(), KryoConverters.serialize(bean))
        assertEquals(bean.name, next.name); assertEquals(bean.password, next.password)
    }

    @Test fun anyTlsFrom113PreservesOrdinaryTls() {
        val old = fixture(2) {
            writeString("test-password"); writeString("example.com")
            writeString("h2"); writeString(""); writeString("chrome")
            writeBoolean(false); writeString("")
            repeat(4) { writeString("") }
        }
        val bean = KryoConverters.deserialize(AnyTLSBean(), old)
        assertEquals("saved-node", bean.name); assertEquals("test-password", bean.password)
        assertEquals("chrome", bean.utlsFingerprint); assertEquals("h2", bean.alpn)
        assertTrue(importableProfile(bean))
        val next = KryoConverters.deserialize(AnyTLSBean(), KryoConverters.serialize(bean))
        assertEquals(bean.name, next.name); assertEquals(bean.sni, next.sni)
    }

    @Test fun vlessFrom113PreservesRealityMuxAndName() {
        val old = fixture(14) {
            writeString("11111111-2222-3333-4444-555555555555"); writeString("")
            writeInt(-1); writeString("tcp")
            writeString("tls"); writeString("example.com"); writeString("")
            writeString(""); writeBoolean(false); writeString("chrome")
            writeString("public-key"); writeString("abcd")
            writeBoolean(false); writeString(""); writeString("")
            writeInt(0); writeBoolean(true); writeBoolean(false); writeInt(1); writeInt(8)
            writeInt(0); writeInt(4); writeInt(4)
            writeBoolean(false); writeInt(100); writeInt(100); writeInt(-1)
        }
        val bean = KryoConverters.deserialize(VMessBean(), old)
        assertEquals("saved-node", bean.name); assertTrue(bean.isVLESS)
        assertEquals("public-key", bean.realityPubKey); assertEquals("abcd", bean.realityShortId)
        assertTrue(bean.enableMux); assertEquals(8, bean.muxConcurrency.toInt())
        val next = KryoConverters.deserialize(VMessBean(), KryoConverters.serialize(bean))
        assertEquals(bean.name, next.name); assertEquals(bean.uuid, next.uuid)
        assertEquals(bean.realityPubKey, next.realityPubKey)
    }

    @Test fun hysteriaFrom113PreservesOrdinaryPortAndAuth() {
        val old = fixture(9) {
            writeInt(2); writeInt(0); writeString("test-password"); writeInt(0)
            writeString(""); writeString("example.com"); writeString("")
            writeInt(0); writeInt(0); writeBoolean(false)
            writeString(""); writeInt(0); writeInt(0); writeBoolean(false)
            writeInt(10); writeString("443"); writeString("salamander"); writeString("")
        }
        val bean = KryoConverters.deserialize(HysteriaBean(), old)
        assertEquals("saved-node", bean.name); assertEquals("test-password", bean.authPayload)
        assertEquals("443", bean.serverPorts); assertTrue(importableProfile(bean))
        val next = KryoConverters.deserialize(HysteriaBean(), KryoConverters.serialize(bean))
        assertEquals(bean.name, next.name); assertEquals(bean.authPayload,next.authPayload)
    }
}
