package io.nekohasekai.sagernet

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NekoParityContractTest {
    private val app = sequenceOf(File("."), File("app"), File("../app"))
        .first { File(it, "src/main/AndroidManifest.xml").isFile }
    private fun source(path: String) = File(app, "src/main/$path").readText()
    private fun kotlin(name: String) = source("java/io/nekohasekai/sagernet/$name.kt")
    private fun absent(name: String) = assertFalse(name, File(app, "src/main/java/io/nekohasekai/sagernet/$name.kt").exists())

    @Test fun standardTileAndStunWithoutHomeWidget() {
        val manifest = source("AndroidManifest.xml")
        assertTrue(manifest.contains("android.service.quicksettings.action.QS_TILE"))
        assertTrue(manifest.contains("StunActivity"))
        assertFalse(manifest.contains("NemuBoxWidget"))
        assertFalse(manifest.contains("NodeSelectDialogActivity"))
        for (name in listOf("bg/SmartAutoStopController", "bg/proto/SpeedTestRunner",
            "ui/ConnectionsFragment", "ui/LiveGraphsFragment", "ui/LanSharingActivity",
            "ui/profile/BalancerSettingsActivity", "ui/dashboard/DashboardManager",
            "utils/LandingIpManager", "utils/DnsLeakTester")) absent(name)
    }

    @Test fun standardNodeOperationsAndSubscriptionControls() {
        val menu = source("res/menu/add_profile_menu.xml")
        for (id in listOf("action_connection_url_test", "action_connection_tcp_ping",
            "action_connection_test_delete_unavailable", "action_remove_duplicate",
            "action_order_by_delay", "action_nemu_favorites")) assertTrue(id, menu.contains(id))
        for (id in listOf("action_speed_test_group", "action_batch_multiselect",
            "action_reorder_profiles", "action_hide_unavailable")) assertFalse(id, menu.contains(id))
        val subscription = source("res/xml/group_preferences.xml")
        for (key in listOf("subscriptionUserAgent", "subscriptionForceResolve",
            "subscriptionDeduplication", "subscriptionAutoUpdate")) assertTrue(key, subscription.contains(key))
        for (key in listOf("subscriptionLockUserAgent", "subscriptionRetainValidNodes",
            "subscriptionFilterRegex", "groupUrlTestUrl")) assertFalse(key, subscription.contains(key))
        val url = kotlin("bg/proto/UrlTest")
        assertTrue(url.contains("private val timeout = 5000"))
        assertTrue(url.contains("DataStore.connectionTestURL"))
    }

    @Test fun standardRouterAndSingleDashboard() {
        val builder = kotlin("fmt/ConfigBuilder")
        assertTrue(builder.contains("external_controller =") && builder.contains("127.0.0.1:9090"))
        assertTrue(builder.contains("enabledRules()"))
        assertFalse(builder.contains("DataStore.dnsHosts"))
        assertFalse(builder.contains("DataStore.enableTLSFragment"))
        assertFalse(builder.contains("BalancerMemberResolver"))
        assertTrue(kotlin("ui/WebviewFragment").contains("DataStore.yacdURL"))
        assertFalse(kotlin("ui/WebviewFragment").contains("DashboardManager"))
    }
    @Test fun standardNodeEditorKeysMatchNekoBox142() {
        val keysByForm = mapOf(
            "standard_v2ray" to listOf("name", "serverAddress", "serverPort", "username", "password", "uuid", "alterId", "encryption", "packetEncoding", "type", "host", "path", "security", "serverWsCategory", "wsMaxEarlyData", "earlyDataHeaderName", "serverSecurityCategory", "sni", "alpn", "certificates", "allowInsecure", "serverTlsCamouflageCategory", "utlsFingerprint", "realityPubKey", "realityShortId", "serverMuxCategory", "enableMux", "muxType", "muxConcurrency", "muxPadding", "serverECHCategory", "enableECH", "echConfig"),
            "shadowsocks" to listOf("name", "serverAddress", "serverPort", "method", "password", "pluginName", "pluginConfig", "sUoT"),
            "hysteria" to listOf("profileName", "protocolVersion", "serverAddress", "serverPorts", "serverObfs", "serverAuthType", "serverPassword", "serverProtocol", "serverSNI", "serverALPN", "serverCertificates", "serverAllowInsecure", "serverUploadSpeed", "serverDownloadSpeed", "serverStreamReceiveWindow", "serverConnectionReceiveWindow", "serverDisableMtuDiscovery", "hopInterval"),
            "mieru" to listOf("profileName", "serverAddress", "serverPort", "serverProtocol", "serverUsername", "serverPassword", "serverMTU"),
            "anytls" to listOf("name", "serverAddress", "serverPort", "password", "sni", "allowInsecure", "alpn", "certificates", "utlsFingerprint"),
            "route" to listOf("routeName", "serverConfig", "routePackages", "routeDomain", "routeIP", "routePort", "routeSource", "routeSourcePort", "routeNetwork", "routeProtocol", "routeOutbound")
        )
        for ((form, expected) in keysByForm) {
            val xml = source("res/xml/${form}_preferences.xml")
            val keyAttribute = Regex("app:key=\"([^\"]+)\"")
            val actual = keyAttribute.findAll(xml).map { it.groupValues[1] }.toList()
            org.junit.Assert.assertEquals(form, expected, actual)
        }
    }

    @Test fun standardDefaultRulesAndMuxWithoutOldExtensions() {
        val manager = kotlin("database/ProfileManager")
        assertTrue(manager.contains("port = \"443\""))
        assertTrue(manager.contains("domains = \"geosite:category-ads-all\""))
        assertTrue(manager.contains("domains = \"googleapis.cn\""))
        assertFalse(manager.contains("Auto-enrich existing Play Store rules"))
        val mux = kotlin("database/ProxyEntity").substringAfter("fun singMux()").substringBefore("fun ")
        assertFalse(mux.contains("muxBrutal"))
        assertFalse(mux.contains("TYPE_SS ->"))
        assertFalse(mux.contains("muxMode"))
        assertTrue(mux.contains("max_streams"))
    }

    @Test fun freshTestDatabaseHasNoLegacyUpgradeOrAutomaticDataDeletion() {
        val db = kotlin("database/SagerDatabase")
        assertTrue(db.contains("version = 12"))
        assertFalse(db.contains("AutoMigration"))
        assertFalse(db.contains("addMigrations"))
        assertFalse(db.contains("fallbackToDestructiveMigration"))
        assertFalse(db.contains("deleteDatabase"))
        assertTrue(db.contains("Room.databaseBuilder"))
        assertTrue(db.contains("abstract fun proxyDao()"))
    }

    @Test fun foregroundServiceChannelExistsBeforeEitherProcessStarts() {
        val app = kotlin("SagerNet")
        val init = app.substringAfter("override fun onCreate()").substringBefore("override fun onConfigurationChanged")
        val bothProcesses = init.substringAfter("if (isMainProcess || isBgProcess) {")
        assertTrue(bothProcesses.contains("updateNotificationChannels()"))
        assertTrue(bothProcesses.indexOf("updateNotificationChannels()") < bothProcesses.indexOf("Libcore.initCore("))
        val channels = app.substringAfter("fun updateNotificationChannels()").substringBefore("fun startService()")
        assertFalse(channels.contains("deleteNotificationChannel"))
        assertTrue(channels.contains("\"service-vpn\""))
        assertTrue(channels.contains("\"service-proxy\""))
        assertTrue(kotlin("bg/VpnService").contains("\"service-vpn\""))
        assertTrue(kotlin("bg/ProxyService").contains("\"service-proxy\""))
    }
}
