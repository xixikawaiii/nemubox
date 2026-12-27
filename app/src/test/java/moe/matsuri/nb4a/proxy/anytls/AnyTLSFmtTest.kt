package moe.matsuri.nb4a.proxy.anytls

import io.nekohasekai.sagernet.fmt.KryoConverters
import org.junit.Assert.*
import org.junit.Test

class AnyTLSFmtTest {
    private fun baseBean() = AnyTLSBean().apply {
        initializeDefaultValues()
        serverAddress = "example.com"
        serverPort = 443
        password = "sample-password"
        sni = "example.com"
        utlsFingerprint = "chrome"
        echConfig = ""
    }

    @Test fun standardOutboundRetainsTLS() {
        val out = buildSingBoxOutboundAnyTLSBean(baseBean())
        assertEquals("anytls", out.type)
        assertEquals("sample-password", out.password)
        assertEquals("example.com", out.tls.server_name)
        assertEquals("chrome", out.tls.utls.fingerprint)
    }

    @Test fun normalRoundTripRetainsCurrentParameters() {
        val bean = baseBean()
        val restored = KryoConverters.deserialize(AnyTLSBean(), KryoConverters.serialize(bean))
        assertEquals(bean.password, restored.password)
        assertEquals(bean.sni, restored.sni)
        assertEquals(bean.utlsFingerprint, restored.utlsFingerprint)
        assertFalse(restored.unsupportedStoredFormat)
    }

    @Test fun oldUnsupportedAuthenticationCannotBeEnabled() {
        val bean = baseBean().apply { unsupportedStoredFormat = true }
        assertTrue(runCatching { buildSingBoxOutboundAnyTLSBean(bean) }.isFailure)
    }
}
