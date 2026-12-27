package io.nekohasekai.sagernet.bg.proto

import android.os.SystemClock
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.ProxyEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.InetAddress
import java.net.Socket

// NekoBox 1.4.2 uses direct TCP handshake latency only for TCP-capable beans.
class TcpPing {
    suspend fun doTest(profile: ProxyEntity): Int = withContext(Dispatchers.IO) {
        val bean = profile.requireBean()
        require(bean.canTCPing())
        val network = SagerNet.underlyingNetwork
        val address = (network?.getAllByName(bean.serverAddress) ?: InetAddress.getAllByName(bean.serverAddress)).first()
        (network?.socketFactory?.createSocket() ?: Socket()).use { socket ->
            socket.soTimeout = 3000
            socket.bind(InetSocketAddress(0))
            val start = SystemClock.elapsedRealtime()
            socket.connect(InetSocketAddress(address, bean.serverPort), 3000)
            (SystemClock.elapsedRealtime() - start).toInt()
        }
    }
}
