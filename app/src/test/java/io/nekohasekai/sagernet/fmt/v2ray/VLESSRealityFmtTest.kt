package io.nekohasekai.sagernet.fmt.v2ray

import io.nekohasekai.sagernet.fmt.KryoConverters
import moe.matsuri.nb4a.SingBoxOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VLESSRealityFmtTest {

    @Test
    fun parseVlessRealityUrlPreservesPublicKeyAfterKryoRoundTrip() {
        val testUrl = "vless://00000000-0000-4000-8000-000000000001@example.invalid:443" +
                "?encryption=none&flow=xtls-rprx-vision&security=reality&sni=dest.example.com" +
                "&fp=chrome&pbk=pLHwDKHl_8VcYAAdSxsqqg9U9vdV0dejpvF-j3iKS4g&sid=0102030405060708#reality-test"

        val bean = parseV2Ray(testUrl)
        assertTrue(bean.isVLESS)
        assertEquals("reality", bean.security)
        assertEquals("dest.example.com", bean.sni)
        assertEquals("chrome", bean.utlsFingerprint)
        assertEquals("pLHwDKHl_8VcYAAdSxsqqg9U9vdV0dejpvF-j3iKS4g", bean.realityPubKey)
        assertEquals("0102030405060708", bean.realityShortId)

        bean.initializeDefaultValues()

        // Test Kryo serialization and deserialization (fixes Issue #76)
        val serializedBytes = KryoConverters.serialize(bean)
        val restored = KryoConverters.deserialize(VMessBean(), serializedBytes)

        assertEquals("reality", restored.security)
        assertEquals("dest.example.com", restored.sni)
        assertEquals("chrome", restored.utlsFingerprint)
        assertEquals("pLHwDKHl_8VcYAAdSxsqqg9U9vdV0dejpvF-j3iKS4g", restored.realityPubKey)
        assertEquals("0102030405060708", restored.realityShortId)

        // Test sing-box outbound generation
        val outbound = buildSingBoxOutboundStandardV2RayBean(restored)
        assertTrue(outbound is SingBoxOptions.Outbound_VLESSOptions)
        val vless = outbound as SingBoxOptions.Outbound_VLESSOptions
        assertEquals("xtls-rprx-vision", vless.flow)
        assertNotNull(vless.tls)
        assertNotNull(vless.tls.reality)
        assertTrue(vless.tls.reality.enabled)
        assertEquals("pLHwDKHl_8VcYAAdSxsqqg9U9vdV0dejpvF-j3iKS4g", vless.tls.reality.public_key)
        assertEquals("0102030405060708", vless.tls.reality.short_id)
        assertEquals("chrome", vless.tls.utls.fingerprint)
        assertEquals("dest.example.com", vless.tls.server_name)
    }

    @Test
    fun vlessFlowNormalizationFiltersUnsupportedFlows() {
        // none / unsupported flows should not be passed to sing-box outbound
        val urlWithoutFlow = "vless://00000000-0000-4000-8000-000000000001@example.com:443?encryption=none"
        val bean = parseV2Ray(urlWithoutFlow)
        bean.initializeDefaultValues()
        val outbound = buildSingBoxOutboundStandardV2RayBean(bean) as SingBoxOptions.Outbound_VLESSOptions
        assertNull(outbound.flow)
    }
}
