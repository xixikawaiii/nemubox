package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.ktx.PreferenceProxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TestSettingsContractTest {

    @Test
    fun freshInstallDefaultsMatchNekoBox142() {
        val defaults = defaultResources()
        assertEquals("http://cp.cloudflare.com/", defaults["default_connection_test_url"])
        assertEquals("5", defaults["default_connection_test_concurrent"])
    }

    @Test
    fun persistedUpgradeValuesWinOverNewDefaults() {
        val values = mutableMapOf<String, Any>(
            Key.CONNECTION_TEST_URL to "http://www.gstatic.com/generate_204",
            Key.CONNECTION_TEST_CONCURRENT to 5,
        )
        val url = proxy(values, Key.CONNECTION_TEST_URL, "http://cp.cloudflare.com/")
        val concurrent = proxy(values, Key.CONNECTION_TEST_CONCURRENT, 10)

        assertEquals("http://www.gstatic.com/generate_204", url.getter(url.name, url.defaultValue()))
        assertEquals(5, concurrent.getter(concurrent.name, concurrent.defaultValue()))

        values[Key.CONNECTION_TEST_URL] = "https://example.com/custom-latency"
        values[Key.CONNECTION_TEST_CONCURRENT] = 3
        assertEquals("https://example.com/custom-latency", url.getter(url.name, url.defaultValue()))
        assertEquals(3, concurrent.getter(concurrent.name, concurrent.defaultValue()))
    }

    @Test
    fun standardLatencyControlsRemainAndIndependentSpeedTestIsRemoved() {
        val preferenceXml = sourceFile("src/main/res/xml/settings_observatory.xml").readText()
        assertTrue(preferenceXml.contains("connectionTestURL"))
        assertTrue(preferenceXml.contains("@string/default_connection_test_url"))
        assertFalse(preferenceXml.contains("speedTest"))
        assertFalse(File("src/main/java/io/nekohasekai/sagernet/bg/proto/SpeedTestRunner.kt").exists())
    }

    private fun defaultResources(): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance()
            .newDocumentBuilder()
            .parse(sourceFile("src/main/res/values/test_settings_defaults.xml"))
        val strings = document.getElementsByTagName("string")
        return buildMap {
            for (index in 0 until strings.length) {
                val node = strings.item(index)
                put(node.attributes.getNamedItem("name").nodeValue, node.textContent.trim())
            }
        }
    }

    private fun <T : Any> proxy(
        values: MutableMap<String, Any>,
        key: String,
        default: T,
    ) = PreferenceProxy(
        name = key,
        defaultValue = { default },
        getter = { name, fallback -> values[name] as? T ?: fallback },
        setter = { name, value -> values[name] = value },
    )

    private fun sourceFile(relative: String): File {
        return sequenceOf(File(relative), File("app", relative))
            .firstOrNull(File::isFile)
            ?: error("Cannot locate project file: $relative")
    }
}
