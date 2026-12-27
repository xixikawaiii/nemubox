package io.nekohasekai.sagernet.fmt

import io.nekohasekai.sagernet.fmt.v2ray.StandardV2RayBean
import io.nekohasekai.sagernet.fmt.wireguard.WireGuardBean
import io.nekohasekai.sagernet.fmt.hysteria.HysteriaBean
import moe.matsuri.nb4a.proxy.anytls.AnyTLSBean

internal fun importableProfile(bean: AbstractBean): Boolean = when (bean) {
    is WireGuardBean -> !bean.unsupportedStoredFormat && bean.name?.startsWith("[AWG-Compat]") != true
    is StandardV2RayBean -> bean.type?.lowercase() !in retiredTransports && !bean.unsupportedStoredEncryption
    is HysteriaBean -> !bean.unsupportedStoredFormat
    is AnyTLSBean -> !bean.unsupportedStoredFormat
    else -> true
}

private val retiredTransports = setOf("xhttp", "splithttp", "kcp")
