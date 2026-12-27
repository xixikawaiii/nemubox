package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.IPv6Mode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class GlassNavigationTest {

    private fun sourceFile(relative: String): File {
        return sequenceOf(File(relative), File("app", relative), File("../app", relative))
            .firstOrNull { it.exists() } ?: File(relative)
    }

    private val ui = "src/main/java/io/nekohasekai/sagernet/ui/"
    @Test
    fun fourPersistentPages() {
        val layout = sourceFile("src/main/res/layout/layout_main.xml").readText()
        assertFalse(layout.contains("DrawerLayout"))
        assertTrue(layout.contains("@+id/glass_tabs"))
        assertTrue(layout.indexOf("@+id/service_row") < layout.indexOf("@+id/glass_tabs"))
        val navigation = sourceFile(ui + "GlassNavigation.kt").readText()
        val ids = listOf("nav_configuration", "nav_group", "nav_settings", "nav_globe")
        val positions = ids.map { navigation.indexOf("R.id." + it) }
        assertTrue(positions.first() >= 0 && positions.zipWithNext().all { it.first < it.second })
        assertFalse(navigation.contains("tabs.visibility"))
        assertTrue(sourceFile(ui + "MainActivity.kt").readText().contains("displayFragmentWithId(R.id.nav_configuration)"))
    }

    @Test
    fun toolsMovedToSettingsAndVersionIsLast() {
        val xml = sourceFile("src/main/res/xml/global_preferences.xml").readText()
        val links = listOf("nav_route", "nav_apps", "nav_logcat",
            "nav_dashboard", "nav_tools")
        val controller = sourceFile(ui + "SettingsPreferenceFragment.kt").readText()
        for (id in links) {
            assertTrue(xml.contains(id))
            assertTrue(controller.contains("R.id." + id))
        }
        assertTrue(xml.lastIndexOf("glass_version") > xml.lastIndexOf("app:icon"))
        assertFalse(xml.contains("nav_about"))
        assertFalse(xml.contains("nav_diagnostics"))
        assertFalse(xml.contains("nav_wallpapers"))
        assertTrue(sourceFile("src/main/res/xml/settings_appearance.xml").readText().contains("nav_wallpapers"))
        assertTrue(sourceFile(ui + "AppearanceSettingsFragment.kt").readText().contains("R.id.nav_wallpapers"))
        val sections = listOf("section_software", "section_routing", "section_dns", "section_inbound", "section_misc")
        val positions = sections.map { xml.indexOf("@string/" + it) }
        assertTrue(positions.first() >= 0 && positions.zipWithNext().all { it.first < it.second })
        assertTrue(controller.contains("setOnLongClickListener"))
    }

    @Test
    fun wallpaperOriginalIsPrivateAndSeparateFromPreview() {
        val source = sourceFile(ui + "PageBackdrop.kt").readText()
        assertTrue(source.contains("noBackupFilesDir"))
        assertTrue(source.contains("page.key"))
        assertTrue(source.contains("output.write(buffer, 0, n)"))
        assertFalse(source.contains(".compress("))
        assertTrue(source.contains("Os.rename("))
    }

    @Test
    fun mainProxyFallbackAndCustomRoutesStayAvailable() {
        val builder = sourceFile("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        assertTrue(builder.contains("tag = TAG_PROXY"))
        assertTrue(builder.contains("outbounds.add(0, Outbound_SelectorOptions()"))
        assertTrue(builder.contains("SagerDatabase.rulesDao.enabledRules()"))
        assertFalse(builder.contains("DataStore.globalMode"))
    }

    @Test
    fun wallpaperPreservesAspectWithoutUpscalingSource() {
        for ((w, h) in listOf(360 to 780, 1920 to 1080, 1440 to 3120)) {
            for ((iw, ih) in listOf(16000 to 1000, 256 to 256, 720 to 1280, 9000 to 12000)) {
                val crop = wallpaperCrop(iw, ih, w, h)
                val cw = crop.right - crop.left
                val ch = crop.bottom - crop.top
                assertTrue(crop.width <= iw && crop.height <= ih)
                assertTrue(crop.left >= 0 && crop.right <= crop.width && cw > 0)
                assertTrue(crop.top >= 0 && crop.bottom <= crop.height && ch > 0)
                assertTrue(kotlin.math.abs(cw.toDouble() * h - ch.toDouble() * w) <= maxOf(w, h) + 1)
            }
        }
    }

    @Test
    fun planeStaysRightAndWaitsForDownwardSwipe() {
        val layout = sourceFile("src/main/res/layout/layout_main.xml").readText()
        assertTrue(layout.substringAfter("@+id/fab_container").substringBefore(">").contains("right|center_vertical"))
        val swipe = HomeSwipe(10f)
        swipe.start(100f, 400f)
        assertTrue(swipe.move(100f, 370f) == true)
        assertTrue(swipe.move(100f, 370f) == null)
        assertTrue(swipe.move(100f, 373f) == null)
        assertTrue(swipe.move(100f, 390f) == false)
        swipe.start(50f, 80f)
        assertTrue(swipe.move(85f, 98f) == null && swipe.move(90f, 30f) == null)
    }

    @Test
    fun actionsAreOnlyInOverflow() {
        val menu = sourceFile("src/main/res/menu/add_profile_menu.xml").readText()
        for (id in listOf("action_connection_url_test", "action_locate_active_profile")) {
            assertFalse(menu.substringBefore("@+id/action_misc").contains(id))
            assertTrue(menu.substringAfter("@+id/action_misc").contains(id))
        }
    }

    @Test
    fun fontsRespectScriptAndEmojiBoundaries() {
        assertTrue(NemuFonts.script(0x4e00) == 0)
        assertTrue(NemuFonts.script(0x20000) == 0)
        assertTrue(NemuFonts.script(0x41) == 1)
        assertTrue(NemuFonts.script(0x39) == 2)
        assertTrue(NemuFonts.script(0xff19) == 2)
        assertTrue(NemuFonts.script(0xff21) == 1)
        assertTrue(NemuFonts.script(0x1f31f) == -1)
    }

    private fun atlas(file: String): List<Place> =
        sourceFile("src/main/assets/globe/" + file + ".dat").inputStream()
            .bufferedReader().useLines { lines -> lines.map { line ->
                val f = line.split('\t')
                Place(f[0],f[1],f[2],GeoPoint(f[3].toDouble(),f[4].toDouble()),f[5].toInt())
            }.toList() }

    @Test
    fun nodeRegionsComeOnlyFromNodeNames() {
        val map = NodeRegions(atlas("countries"), atlas("cities"))
        assertTrue(map.origins.all { it.code == "CN" })
        assertTrue(map.origins.any { it.chinese == "上海" })
        for ((name, expected) in mapOf(
            "🇯🇵 日本·移动01" to "日本", "JP-大阪02" to "大阪", "中国香港 02" to "香港", "JP-Tokyo-3" to "东京",
            "香港 · 电信02" to "香港", "新加坡 01" to "新加坡", "🇺🇸 LAX" to "洛杉矶",
            "台湾 01" to "台湾", "DE-FRA" to "法兰克福", "JP-纽约" to "日本", "US San Jose" to "圣何塞",
            "US 01" to "美国", "日本 东京" to "东京", "GB London" to "伦敦", "HK01" to "香港")) {
            val actual = map.resolve(name)?.chinese
            assertTrue(name + " matched " + actual, actual == expected)
        }
        for (label in listOf("剩余流量 1.33 TB", "到期 日本", "10.0.0.11", "node-001", "aws20261224", "123 GB"))
            assertTrue(label, map.resolve(label) == null)
        val all = sequenceOf(1L to "JP Tokyo 01", 2L to "东京 02", 3L to "新加坡", 4L to "未命名")
        val first = map.collect(all, 2L)
        assertTrue(first.places.size == 2 && first.current?.chinese == "东京")
        assertTrue(map.collect(all, 3L).current?.code == "SG")
        assertTrue(map.collect(all, 4L).current == null)
        assertTrue(map.collect(all, 0L).current == null)
    }

    @Test
    fun greatCircleAndCameraStayAligned() {
        val start = GeoPoint(31.23,121.47)
        val end = GeoPoint(35.69,139.75)
        val arc = FlightArc(start,end)
        val camera = PlanetCamera(arc.midPoint())
        assertTrue(arc.distanceKm in 1700.0..1900.0)
        assertTrue(camera.project(start.unit).x < 0 && camera.project(end.unit).x > 0)
        val v = camera.project(start.unit)
        assertTrue(camera.unproject(v.x,v.y,v.z).dot(start.unit) > .999999)
        assertTrue(FlightArc(GeoPoint(0.0,179.0),GeoPoint(0.0,-179.0)).distanceKm < 230)
        assertTrue(FlightArc(start,start).distanceKm < .1)
        assertTrue(FlightArc(GeoPoint(0.0,0.0),GeoPoint(0.0,180.0)).midPoint().isValid())
        assertTrue(sourceFile(ui + "PlanetView.kt").readText().contains("ScaleGestureDetector"))
        assertTrue(boundedPlanetZoom(.3f) == .82f && boundedPlanetZoom(1.6f) == 1.32f)
        assertTrue(boundedPlanetZoom(Float.NaN) == 1f && boundedPlanetZoom(1.15f) == 1.15f)
        assertTrue(sourceFile("src/main/assets/globe/night.jpg").length() > 100000L)
        assertFalse(sourceFile("src/main/assets/globe/earth.frag").readText().contains("grid"))
    }

    @Test
    fun compactFloatingControlsAndProfileLabels() {
        assertTrue(NodePresentation.protocol("VLESS · Reality") == "VLESS")
        assertTrue(NodePresentation.protocol("VLESS + XHTTP") == "VLESS + XHTTP")
        val width = NodePresentation.dockWidthDp(360,1f)
        assertTrue(width == 268)
        assertTrue(NodePresentation.dockWidthDp(393, 1f) == 293)
        assertTrue(NodePresentation.dockWidthDp(800, 1f) <= 420)
        val dock = 360 - 22
        val right = NodePresentation.launchRightMargin(dock, width, NodePresentation.SERVICE_ROW_WIDTH_DP)
        assertTrue(kotlin.math.abs((dock - right - NodePresentation.SERVICE_ROW_WIDTH_DP / 2f) - (dock + width) / 2f) <= 1f)
        assertTrue(NodePresentation.launchRightMargin(158, 158, 64) == 0)
        assertTrue(NodePresentation.dockWidthDp(180,1f) <= 168)
        val home = sourceFile(ui + "ConfigurationFragment.kt").readText()
        assertTrue(home.contains("setAutoSizeTextTypeUniformWithConfiguration"))
        assertTrue(home.contains("configurationListView.clipToPadding = false"))
        assertTrue(sourceFile("src/main/res/layout/layout_main.xml").readText().contains("@+id/corner_light"))
    }

    @Test
    fun cyanDockIsEdgeToEdgeAndSingleGroupFills() {
        assertTrue(ConfigurationFragment.computeFixedTabWeights(listOf(24), 20, 350) == listOf(1f))
        assertTrue(ConfigurationFragment.computeFixedTabWeights(listOf(24, 80), 20, 350) == listOf(1f, 1f))
        assertTrue(ConfigurationFragment.computeFixedTabWeights(emptyList(), 20, 350) == null)
        val groupLayout = sourceFile("src/main/res/layout/layout_group_list.xml").readText()
        assertTrue(groupLayout.contains("tabIndicatorFullWidth=\"true\""))
        assertTrue(groupLayout.contains("tabMaxWidth=\"4096dp\""))
        val main = sourceFile(ui + "MainActivity.kt").readText()
        assertTrue(main.contains("window.navigationBarColor = Color.TRANSPARENT"))
        val dock = sourceFile(ui + "GlassNavigation.kt").readText()
        assertTrue(dock.contains("NodePresentation.ACTIVE_TAB_FILL"))
        assertTrue(dock.contains("tab.label.setTextColor(ink)"))
        assertTrue(dock.contains("tab.icon.imageTintList = ColorStateList.valueOf(ink)"))
        assertTrue(NodePresentation.ACTIVE_TAB_INK == 0xFF005F56.toInt())
        assertTrue(NodePresentation.ACTIVE_TAB_FILL == 0xFFB7EBDF.toInt())
        assertTrue(NodePresentation.DOCK_HEIGHT_DP == 52)
        assertTrue(NodePresentation.DOCK_BOTTOM_GAP_DP == 2)
        assertTrue(dock.contains("bottomMargin = bars.bottom + view.dip(NodePresentation.DOCK_BOTTOM_GAP_DP)"))
        assertTrue(NodePresentation.FAB_DIAMETER_DP == 56)
        assertTrue(NodePresentation.NODE_SCROLL_CLEARANCE_DP >= NodePresentation.DOCK_HEIGHT_DP + 84)
    }

    @Test
    fun roundedDockIconsAndTextAreCenteredTogether() {
        val dock = sourceFile(ui + "GlassNavigation.kt").readText()
        assertTrue(dock.contains("orientation = LinearLayout.VERTICAL"))
        assertTrue(dock.contains("gravity = Gravity.CENTER"))
        assertTrue(dock.contains("surface.addView(icon"))
        assertTrue(dock.contains("surface.addView(label"))
        assertTrue(dock.contains("contentDescription = host.getString(page.label)"))
        assertTrue(dock.contains("LinearLayout.LayoutParams(0, -1, 1f)"))
        for (name in listOf("nodes", "groups", "settings", "globe")) {
            val drawable = "ic_glass_round_" + name
            assertTrue(dock.contains("R.drawable." + drawable))
            val vector = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(sourceFile("src/main/res/drawable/" + drawable + ".xml"))
            assertTrue(vector.documentElement.nodeName == "vector")
            val paths = vector.getElementsByTagName("path")
            assertTrue(paths.length > 0)
            for (i in 0 until paths.length) {
                val attrs = paths.item(i).attributes
                assertTrue(attrs.getNamedItem("android:strokeLineCap").nodeValue == "round")
                assertTrue(attrs.getNamedItem("android:strokeLineJoin").nodeValue == "round")
            }
        }
    }

    @Test
    fun foldArrowsAreHiddenWithoutRemovingCollapseActions() {
        val home = sourceFile(ui + "ConfigurationFragment.kt").readText()
        assertFalse(home.contains("R.drawable.ic_fold_open"))
        assertFalse(home.contains("R.drawable.ic_fold_closed"))
        assertTrue(home.contains("getCurrentGroupFragment()?.toggleNodes()"))
        assertTrue(home.contains("setOnClickListener { toggleNodes() }"))
        assertTrue(home.contains("collapsed = !collapsed"))
        assertTrue(home.contains("if (collapsed) View.GONE else View.VISIBLE"))
        assertTrue(home.contains("ViewCompat.setStateDescription"))
    }

    @Test
    fun settingsUseFiveOrderedSectionsAndUniqueControls() {
        val parser = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val xml = parser.parse(sourceFile("src/main/res/xml/global_preferences.xml"))
        val categories = xml.getElementsByTagName("PreferenceCategory")
        val expected = listOf(
            listOf("isAutoConnect", "screenUI", "nightTheme", "serviceMode", "tunImplementation", "mtu", "acquireWakeLock", "logLevel", "globalCustomConfig"),
            listOf("nav_apps", "bypassLan", "bypassLanInCore", "trafficSniffing", "resolveDestination", "ipv6Mode", "rulesProvider"),
            listOf("remoteDns", "domain_strategy_for_remote", "directDns", "domain_strategy_for_direct", "domain_strategy_for_server", "enableDnsRouting", "enableFakeDns"),
            listOf("mixedPort", "appendHttpProxy", "allowAccess"),
        )
        assertTrue(categories.length == 5)
        val seen = mutableSetOf<String>()
        for (i in 0 until categories.length) {
            val elements = categories.item(i).childNodes
            val keys = (0 until elements.length).mapNotNull { n ->
                elements.item(n).attributes?.getNamedItem("app:key")?.nodeValue
            }
            if (i < 4) assertTrue(keys.toString(), keys == expected[i])
            else assertTrue(keys.containsAll(listOf("nav_route","nav_logcat","screenAdvanced","meteredNetwork","screenObservatory","nav_tools")))
            keys.forEach { assertTrue(it,seen.add(it)) }
        }
        assertTrue("nav_apps" in seen && "proxyApps" !in seen && "screenVPN" !in seen)
        for (name in listOf("advanced", "appearance", "observatory")) {
            val nodes = parser.parse(sourceFile("src/main/res/xml/settings_" + name + ".xml")).getElementsByTagName("*")
            for (index in 0 until nodes.length) {
                val key = nodes.item(index).attributes?.getNamedItem("app:key")?.nodeValue ?: continue
                assertTrue(key,seen.add(key))
            }
        }
        assertTrue(seen.containsAll(listOf("nightTheme","allowAccess","meteredNetwork","nav_wallpapers")))
    }

    @Test
    fun repeatedConnectedUpdatesRetainLatencyOnlyForTheSameProfile() {
        assertTrue(NodePresentation.keepConnectedMeasurement(true, 12, 12))
        assertFalse(NodePresentation.keepConnectedMeasurement(true, 12, 13))
        assertFalse(NodePresentation.keepConnectedMeasurement(false, 12, 12))
        assertFalse(NodePresentation.keepConnectedMeasurement(true, 0, 0))
        assertTrue(NodePresentation.showStoredTestResult(true, false, true))
        assertFalse(NodePresentation.showStoredTestResult(true, true, true))
        assertFalse(NodePresentation.showStoredTestResult(true, false, false))
        assertTrue(NodePresentation.showStoredTestResult(false, true, true))
        val stats = sourceFile("src/main/java/io/nekohasekai/sagernet/widget/NodeStats.kt").readText()
        assertTrue(stats.contains("if (!preserveMeasurement) status"))
        assertTrue(stats.contains("keepConnectedMeasurement(previousState.connected, id, nextId)"))
        val home = sourceFile(ui + "ConfigurationFragment.kt").readText()
        assertTrue(home.contains("liveStatus.isNotBlank(), profileStatus.text.isNotEmpty()"))
    }

    @Test
    fun nodeDetailsNeverFollowARecycledOrPendingRow() {
        assertTrue(NodePresentation.simple(1))
        assertFalse(NodePresentation.simple(0))
        assertTrue(NodePresentation.showStats(12, 12, true, false))
        assertFalse(NodePresentation.showStats(13, 12, true, false))
        assertFalse(NodePresentation.showStats(12, 12, false, false))
        assertFalse(NodePresentation.showStats(12, 12, true, true))
        assertFalse(NodePresentation.showStats(0, 0, true, false))
        val home = sourceFile("src/main/res/layout/layout_main.xml").readText()
        assertFalse(home.contains("StatsBar"))
        assertTrue(home.contains("fabCustomSize=\"56dp\""))
        assertTrue(sourceFile("src/main/res/layout/layout_profile.xml").readText().contains("node_details_slot"))
        assertTrue(sourceFile("src/main/res/drawable/ic_service_connected.xml").readText().contains("ic_service_active"))
    }

    @Test
    fun appearanceAndNetworkControlsMatchTheReducedSet() {
        val xml = sourceFile("src/main/res/xml/settings_appearance.xml").readText()
        val root = sourceFile("src/main/res/xml/global_preferences.xml").readText()
        val extras = sourceFile("src/main/res/xml/settings_advanced.xml").readText()
        val menu = sourceFile("src/main/res/menu/add_profile_menu.xml").readText()
        val section = xml.substringAfter("@string/cag_notification").substringBefore("</PreferenceCategory>")
        val keys = Regex("""app:key="([^"]+)"""").findAll(section).map { it.groupValues[1] }.toList()
        assertTrue(keys.toString(), keys == listOf("showDirectSpeed", "speedInterval", "profileTrafficStatistics",
            "showGroupInNotification", "notificationPermission"))
        for (key in listOf("screenCore", "remoteDnsPresets", "directDnsPresets", "profileCardStyle",
            "compactProfileRows", "motionEffectLevel", "liveUpdateEnabled", "strictRoute", "blockQuic")) {
            assertFalse(key, (xml + root + extras).contains(key))
        }
        for (id in listOf("action_speed_test_group", "action_card_style")) assertFalse(id, menu.contains(id))
        fun defaultBefore(source: String, key: String) =
            source.substringBefore("app:key=\"" + key + "\"").substringAfterLast("app:defaultValue=\"").substringBefore('"')
        assertTrue(defaultBefore(xml, "profileViewMode") == "1")
        assertTrue(defaultBefore(root, "mtu") == "9000")
        assertTrue(defaultBefore(extras, "networkChangeResetConnections") == "true")
        assertTrue(sourceFile(ui + "SettingsPositions.kt").readText().contains("scrollToPositionWithOffset"))
        assertFalse(sourceFile(ui + "NemuFonts.kt").readText().contains("length > 2048"))
    }

    @Test
    fun userIconsUseOriginalFilesAndExplicitShortcutRequests() {
        val source = sourceFile(ui + "CustomIconFragment.kt").readText()
        assertTrue(source.contains("PageWallpapers.storeOriginal"))
        assertTrue(source.contains("pinIcon.setOnClickListener"))
        assertTrue(source.contains("requestPinShortcut"))
        assertTrue(sourceFile("src/main/AndroidManifest.xml").readText().contains("QS_TILE"))
        val network = sourceFile(ui + "NetworkFragment.kt").readText()
        assertTrue(sourceFile(ui + "LogcatFragment.kt").readText().contains("SendLog.sendLog"))
        assertTrue(network.contains("StunActivity::class.java"))
        assertTrue(network.contains("startActivity("))
        val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
        assertFalse(manifest.contains("ToolboxSpeedTestActivity"))
        assertFalse(manifest.contains("LanSharingActivity"))
    }

    @Test
    fun foldContainsBothQuotaAndNodes() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(sourceFile("src/main/res/layout/layout_profile_list.xml"))
        val elements = xml.getElementsByTagName("*")
        fun byId(id: String) = (0 until elements.length).map { elements.item(it) }
            .first { it.attributes?.getNamedItem("android:id")?.nodeValue == "@+id/" + id }
        for (name in listOf("card_subscription_info","tv_expire_date","tv_traffic_remaining","configuration_list")) {
            val stack = byId("node_stack")
            assertTrue(name,generateSequence(byId(name)) { it.parentNode }.any { it === stack })
        }
    }
}
