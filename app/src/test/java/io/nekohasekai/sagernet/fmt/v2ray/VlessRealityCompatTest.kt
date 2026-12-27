package io.nekohasekai.sagernet.fmt.v2ray

import io.nekohasekai.sagernet.fmt.KryoConverters
import org.junit.Assert.*
import org.junit.Test

class VlessRealityCompatTest {
    @Test fun roundtripRetainsOrdinaryRealityProfile() {
        val bean = VMessBean().apply {
            alterId = -1
            serverAddress = "example.invalid"
            serverPort = 443
            uuid = "00000000-0000-4000-8000-000000000003"
            security = "tls"
            sni = "example.invalid"
            utlsFingerprint = "chrome"
            realityPubKey = "0Dg3TKTZfpPoz8Dsp45z_puHgLBIvCsIb1Nz80w9MDU"
            realityShortId = "1112131415161718"
            initializeDefaultValues()
        }
        val restored = KryoConverters.deserialize(VMessBean(), KryoConverters.serialize(bean))
        assertTrue(restored.isVLESS)
        assertEquals(bean.uuid, restored.uuid)
        assertEquals(bean.realityPubKey, restored.realityPubKey)
        assertEquals(bean.realityShortId, restored.realityShortId)
        assertEquals(bean.utlsFingerprint, restored.utlsFingerprint)
    }
}
