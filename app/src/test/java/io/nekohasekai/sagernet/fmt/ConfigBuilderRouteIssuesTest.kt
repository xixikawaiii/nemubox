package io.nekohasekai.sagernet.fmt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression coverage for user-defined routing and default speed test parameters.
 */
class ConfigBuilderRouteIssuesTest {

    private fun resolveSourceFile(relativeFromApp: String): File {
        val direct = File(relativeFromApp)
        if (direct.isFile) return direct
        val fromRoot = File("app", relativeFromApp)
        if (fromRoot.isFile) return fromRoot
        error("Unable to locate source file: $relativeFromApp (cwd=${File(".").absolutePath})")
    }

    @Test
    fun downloadManagerRemovedFromRoutingRulesWhilePreservedInTunWhitelist() {
        val configBuilder = resolveSourceFile("src/main/java/io/nekohasekai/sagernet/fmt/ConfigBuilder.kt").readText()
        val profileManager = resolveSourceFile("src/main/java/io/nekohasekai/sagernet/database/ProfileManager.kt").readText()
        val vpnService = resolveSourceFile("src/main/java/io/nekohasekai/sagernet/bg/VpnService.kt").readText()

        assertFalse(
            "ConfigBuilder must not force com.android.providers.downloads into user rule packages",
            configBuilder.contains("com.android.providers.downloads"),
        )
        val beforeStripSection = profileManager.substringBefore("Strip legacy injected system download manager packages")
        assertFalse(
            "ProfileManager default rule definitions/upgrades must not inject com.android.providers.downloads",
            beforeStripSection.contains("com.android.providers.downloads"),
        )
        assertTrue(
            "ProfileManager must actively strip legacy com.android.providers.downloads from existing Play Store rules",
            profileManager.contains("rule.packages = rule.packages - setOf(") &&
                profileManager.contains("\"com.android.providers.downloads\""),
        )
        assertTrue(
            "VpnService TUN whitelist must keep DownloadManager allowed so Play Store downloads keep working",
            vpnService.contains("com.android.providers.downloads"),
        )
    }


}