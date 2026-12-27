package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.util.Linkify
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.databinding.LayoutAboutBinding
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.plugin.PluginManager.loadString
import io.nekohasekai.sagernet.ui.about.addAboutLink
import io.nekohasekai.sagernet.ui.about.showAboutSheet
import io.nekohasekai.sagernet.ui.about.showCoreDetails
import io.nekohasekai.sagernet.ui.motion.SmoothMotion
import io.nekohasekai.sagernet.utils.PackageCache
import io.nekohasekai.sagernet.widget.ListListener
import java.io.StringReader
import java.util.Properties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import libcore.Libcore
import moe.matsuri.nb4a.plugin.Plugins
import moe.matsuri.nb4a.utils.Util
import org.json.JSONArray
import org.json.JSONObject

class AboutFragment : ToolbarFragment(R.layout.layout_about) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val binding = LayoutAboutBinding.bind(view)
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                CustomAppIcon.preview(appContext, binding.aboutLogo.layoutParams.width)
            }
            bitmap?.let(binding.aboutLogo::setImageBitmap)
        }

        ViewCompat.setOnApplyWindowInsetsListener(view, ListListener)
        toolbar.setTitle(R.string.menu_about)
        val background = android.graphics.Color.TRANSPARENT
        toolbar.setTitleTextColor(ContextCompat.getColor(requireContext(), R.color.about_primary))
        view.setBackgroundColor(background)
        view.findViewById<View>(R.id.appbar).setBackgroundColor(background)
        binding.aboutHeroVersion.text = SagerNet.appVersionNameForDisplay

        binding.aboutHeroVersion.setOnClickListener {
            requireContext().launchCustomTab("https://github.com/xixikawaiii/nemubox/releases")
        }
        if (savedInstanceState == null && SmoothMotion.isEnabled()) {
            binding.aboutLogo.apply {
                scaleX = 0.91f
                scaleY = 0.91f
                alpha = 0f
                animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).start()
            }
        }

        binding.aboutLinks.apply {
            addAboutLink(R.drawable.ic_about_source, getString(R.string.about_source), "GitHub", external = true) {
                context.launchCustomTab("https://github.com/xixikawaiii/nemubox")
            }
            addAboutLink(R.drawable.ic_about_license, getString(R.string.about_license), getString(R.string.about_gpl)) {
                showLicense(it)
            }
        }
        binding.aboutBattery.setOnClickListener {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", app.packageName, null)))
        }

    }

    override fun onResume() {
        super.onResume()
        val pm = app.getSystemService(Context.POWER_SERVICE) as PowerManager
        requireView().findViewById<View>(R.id.about_battery).isVisible =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !pm.isIgnoringBatteryOptimizations(app.packageName)
    }

    private fun showLicense(anchor: View) {
        val ctx = anchor.context
        viewLifecycleOwner.lifecycleScope.launch {
            val license = withContext(Dispatchers.IO) {
                buildString {
                    append(ctx.assets.open("LICENSE").bufferedReader().use { it.readText() })
                    for (file in ctx.assets.list("licenses").orEmpty().sorted()) {
                        append("\n\n").append(file.removeSuffix(".txt")).append("\n\n")
                        append(ctx.assets.open("licenses/" + file).bufferedReader().use { it.readText() })
                    }
                }
            }
            val content = TextView(ctx).apply {
                text = license
                textSize = 13f
                setTextIsSelectable(true)
                setTextColor(ctx.getColorAttr(android.R.attr.textColorPrimary))
                setLineSpacing(0f, 1.25f)
                Linkify.addLinks(this, Linkify.EMAIL_ADDRESSES or Linkify.WEB_URLS)
            }
            ctx.showAboutSheet(anchor, content, getString(R.string.about_license))
        }
    }

    class AboutContent : Fragment() {

        override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
            LinearLayout(inflater.context).apply { orientation = LinearLayout.VERTICAL }

        override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
            super.onViewCreated(view, savedInstanceState)
            val list = view as LinearLayout
            val info = Libcore.versionBox()
            list.addAboutLink(R.drawable.ic_about_core, getString(R.string.about_core),
                info.lineSequence().first().substringAfter(":").trim()
            ) { anchor -> anchor.context.showCoreDetails(anchor, info) }

            viewLifecycleOwner.lifecycleScope.launch {
                val plugins = withContext(Dispatchers.IO) {
                    PackageCache.awaitLoadSync()
                    PackageCache.installedPluginPackages.values.mapNotNull { pkg ->
                        try {
                            val id = pkg.providers?.firstOrNull()?.loadString(Plugins.METADATA_KEY_ID)
                            if (id.isNullOrBlank()) null else id to pkg
                        } catch (e: Exception) {
                            Logs.w(e)
                            null
                        }
                    }
                }
                for ((id, pkg) in plugins) {
                    list.addAboutLink(R.drawable.ic_baseline_nfc_24,
                        getString(R.string.version_x, id) + " (" + Plugins.displayExeProvider(pkg.packageName) + ")",
                        "v" + pkg.versionName, external = true
                    ) {
                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", pkg.packageName, null)))
                    }
                }
            }
        }

        companion object {

            data class ReleaseCandidate(
                val tag: String,
                val displayName: String,
                val htmlUrl: String,
            )

            private val numberRegex = Regex("\\d+")

            fun isTrustedReleaseUrl(url: String): Boolean {
                val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
                return uri.scheme.equals("https", ignoreCase = true) &&
                    uri.host.equals("github.com", ignoreCase = true) &&
                    uri.userInfo == null &&
                    (uri.port == -1 || uri.port == 443) &&
                    (uri.path?.startsWith("/xixikawaiii/nemubox/releases/") == true ||
                        uri.path == "/xixikawaiii/nemubox/releases")
            }

            fun resolveTrustedReleaseUrl(candidateUrl: String?, tag: String?): String {
                val trimmed = candidateUrl?.trim().orEmpty()
                if (isTrustedReleaseUrl(trimmed)) return trimmed
                val cleanTag = tag?.trim().orEmpty()
                return if (cleanTag.isNotEmpty() && !cleanTag.contains('/') && !cleanTag.contains('\\') && !cleanTag.contains("..")) {
                    "https://github.com/xixikawaiii/nemubox/releases/tag/${java.net.URLEncoder.encode(cleanTag, "UTF-8")}"
                } else {
                    "https://github.com/xixikawaiii/nemubox/releases"
                }
            }

            fun selectBestRelease(arr: JSONArray, targetIsPreview: Boolean): ReleaseCandidate? {
                var best: ReleaseCandidate? = null
                for (i in 0 until arr.length()) {
                    val rel = arr.optJSONObject(i) ?: continue
                    if (rel.optBoolean("draft", false)) continue
                    val tag = rel.optString("tag_name").trim()
                    if (tag.isBlank()) continue
                    val name = rel.optString("name").trim()
                    val isPre = rel.optBoolean("prerelease", false) ||
                        isPreKeyword(tag) ||
                        isPreKeyword(name)
                    if (isPre != targetIsPreview) continue
                    val htmlUrl = resolveTrustedReleaseUrl(rel.optString("html_url"), tag)
                    if (best == null || compareVersionNames(tag, best.tag) > 0) {
                        best = ReleaseCandidate(
                            tag = tag,
                            displayName = name.ifBlank { tag },
                            htmlUrl = htmlUrl,
                        )
                    }
                }
                return best
            }

            fun buildFallbackMetadataUrls(cacheBuster: Long): List<String> = listOf(
                "https://raw.githubusercontent.com/xixikawaiii/nemubox/main/nb4a.properties?t=$cacheBuster",
                "https://fastly.jsdelivr.net/gh/xixikawaiii/nemubox@main/nb4a.properties?t=$cacheBuster",
                "https://cdn.jsdelivr.net/gh/xixikawaiii/nemubox@main/nb4a.properties?t=$cacheBuster",
            )

            fun resolveFallbackVersion(props: Properties, targetIsPreview: Boolean): String {
                return if (targetIsPreview) {
                    (props.getProperty("PRE_VERSION_NAME") ?: props.getProperty("VERSION_NAME")).orEmpty().trim()
                } else {
                    (props.getProperty("LATEST_RELEASE_VERSION") ?: props.getProperty("VERSION_NAME")).orEmpty().trim()
                }
            }

            /**
             * Compares two version strings according to Semantic Versioning principles:
             * 1. Strips leading 'v', 'V', or 'NemuBox ' prefix.
             * 2. Extracts base version numbers (before '-') and compares them numerically segment by segment.
             * 3. When numeric segments are identical:
             *    - A version without a prerelease suffix (e.g. "26.11.2") is HIGHER than a version with a prerelease suffix (e.g. "26.11.2-preview").
             *    - If both have prerelease suffixes, compares the numbers in the suffix.
             *
             * Returns > 0 if [a] is newer than [b], < 0 if older, and 0 if equal.
             */
            fun compareVersionNames(a: String, b: String): Int {
                val cleanA = cleanVersion(a)
                val cleanB = cleanVersion(b)

                val baseA = cleanA.substringBefore("-")
                val baseB = cleanB.substringBefore("-")

                val numsA = extractVersionNumbers(baseA)
                val numsB = extractVersionNumbers(baseB)

                val maxLen = maxOf(numsA.size, numsB.size)
                for (i in 0 until maxLen) {
                    val na = numsA.getOrElse(i) { 0L }
                    val nb = numsB.getOrElse(i) { 0L }
                    if (na != nb) {
                        return if (na > nb) 1 else -1
                    }
                }

                // Base numbers are completely identical
                val isPreA = cleanA.contains("-") || isPreKeyword(cleanA)
                val isPreB = cleanB.contains("-") || isPreKeyword(cleanB)

                if (!isPreA && isPreB) {
                    // a is a stable release, b is a preview of the same base -> a is newer!
                    return 1
                }
                if (isPreA && !isPreB) {
                    // a is a preview, b is a stable release of the same base -> a is older!
                    return -1
                }
                if (isPreA && isPreB) {
                    // Both are prereleases: compare numbers in the suffix if any
                    val suffixA = cleanA.substringAfter("-", "")
                    val suffixB = cleanB.substringAfter("-", "")
                    val sufNumsA = extractNumbers(suffixA)
                    val sufNumsB = extractNumbers(suffixB)
                    val maxSufLen = maxOf(sufNumsA.size, sufNumsB.size)
                    if (maxSufLen > 0) {
                        for (i in 0 until maxSufLen) {
                            val sa = sufNumsA.getOrElse(i) { 0L }
                            val sb = sufNumsB.getOrElse(i) { 0L }
                            if (sa != sb) {
                                return if (sa > sb) 1 else -1
                            }
                        }
                    }
                    return suffixA.compareTo(suffixB)
                }

                return 0
            }

            private fun cleanVersion(v: String): String =
                v.trim()
                    .replace(Regex("(?i)^NemuBox\\s*"), "")
                    .replace(Regex("(?i)^v"), "")
                    .trim()

            private fun isPreKeyword(s: String): Boolean =
                s.contains("preview", ignoreCase = true) ||
                        s.contains("beta", ignoreCase = true) ||
                        s.contains("alpha", ignoreCase = true) ||
                        s.contains("rc", ignoreCase = true)

            private fun extractVersionNumbers(base: String): List<Long> =
                base.split(".").mapNotNull { it.trim().toLongOrNull() }

            private fun extractNumbers(segment: String): List<Long> =
                numberRegex.findAll(segment).mapNotNull { it.value.toLongOrNull() }.toList()

        }

    }

}
