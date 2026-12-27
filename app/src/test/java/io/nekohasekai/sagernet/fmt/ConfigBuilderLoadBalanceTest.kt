package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.Key
import moe.matsuri.nb4a.SingBoxOptions
import moe.matsuri.nb4a.makeSingBoxRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ConfigBuilderLoadBalanceTest {


    @Test
    fun mapThreeStacksAndRetiredSingTunValue() {
        val stacks = (0..3).map { io.nekohasekai.sagernet.TunImplementation.stackName(it) }
        assertEquals(listOf("gvisor", "system", "mixed", "gvisor"), stacks)
    }

    @Test
    fun fakeDnsUsesLegacyTopLevelPoolWithTaggedServer() {
        val dns = SingBoxOptions.DNSOptions().apply {
            fakeip = SingBoxOptions.DNSFakeIPOptions().apply {
                enabled = true
                inet4_range = "198.18.0.0/15"
                inet6_range = "fc00::/18"
            }
            servers = listOf(SingBoxOptions.DNSServerOptions().apply {
                address = "fakeip"
                tag = "dns-fake"
            })
        }
        val root = moe.matsuri.nb4a.utils.JavaUtil.gson.toJsonTree(dns.asMap()).asJsonObject
        assertEquals("198.18.0.0/15", root.getAsJsonObject("fakeip").get("inet4_range").asString)
        assertEquals("fakeip", root.getAsJsonArray("servers")[0].asJsonObject.get("address").asString)
    }



}
