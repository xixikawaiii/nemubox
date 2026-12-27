package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Toast
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Action
import io.nekohasekai.sagernet.IPv6Mode
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.ui.settings.BaseSettingsPreferenceFragment
import io.nekohasekai.sagernet.utils.Theme
import moe.matsuri.nb4a.ui.EditConfigPreference
import moe.matsuri.nb4a.ui.LongClickListPreference
import moe.matsuri.nb4a.ui.SimpleMenuPreference

/** Each original preference still writes through the same global data store. */
class SettingsPreferenceFragment : BaseSettingsPreferenceFragment() {
    override val preferenceResId = R.xml.global_preferences

    private lateinit var mixedPort: EditTextPreference
    private var globalCustomConfig: EditConfigPreference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        DataStore.initGlobal()
        super.onCreatePreferences(savedInstanceState, rootKey)
        bindSoftware()
        bindRoutes()
        bindDns()
        bindInbound()
        if (android.os.Build.VERSION.SDK_INT < 29) {
            findPreference<Preference>(Key.METERED_NETWORK)?.isVisible = false
        }
        findPreference<Preference>(Key.METERED_NETWORK)?.onPreferenceChangeListener = reloadListener

        val destinations = mapOf(
            "nav_route" to R.id.nav_route,
            "nav_apps" to R.id.nav_apps,
            "nav_logcat" to R.id.nav_logcat,
            "nav_dashboard" to R.id.nav_dashboard,
            "nav_tools" to R.id.nav_tools,
        )
        destinations.forEach { (key, id) ->
            requireNotNull(findPreference<Preference>(key)).setOnPreferenceClickListener {
                (activity as? MainActivity)?.displayFragmentWithId(id)
                true
            }
        }
        findPreference<VersionPreference>("glass_version")?.openAbout = {
            (activity as? MainActivity)?.displayFragmentWithId(R.id.nav_about) == true
        }
    }

    override fun onResume() {
        super.onResume()
        globalCustomConfig?.notifyChanged()
        findPreference<Preference>("nav_dashboard")?.isVisible = DataStore.enableClashAPI
        findPreference<Preference>("nav_apps")?.setSummary(when {
            !DataStore.proxyApps -> R.string.nb_apps_off
            DataStore.bypass -> R.string.nb_apps_exclude
            else -> R.string.nb_apps_include
        })
        updateInbound()
    }

    private fun bindSoftware() {
        findPreference<SimpleMenuPreference>(Key.NIGHT_THEME)?.setOnPreferenceChangeListener { _, newTheme ->
            val mode = (newTheme as String).toInt()
            DataStore.nightTheme = mode
            Theme.currentNightMode = mode
            Theme.applyNightTheme()
            val ctx = requireContext().applicationContext
            ctx.sendBroadcast(Intent(Action.REFRESH_NOTIFICATION).setPackage(ctx.packageName))
            (activity as? ThemedActivity)?.requestRecreateOnce() ?: activity?.recreate()
            true
        }
        findPreference<SimpleMenuPreference>(Key.SERVICE_MODE)?.setOnPreferenceChangeListener { _, newMode ->
            val mode = newMode as String
            if (mode != DataStore.serviceMode && DataStore.serviceState.started) SagerNet.stopService()
            updateInbound(mode = mode)
            true
        }
        findPreference<SimpleMenuPreference>(Key.TUN_IMPLEMENTATION)?.apply {
            value = DataStore.tunImplementation.toString()
            onPreferenceChangeListener = reloadListener
        }
        findPreference<Preference>(Key.MTU)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.ACQUIRE_WAKE_LOCK)?.onPreferenceChangeListener = reloadListener
        val logLevel = findPreference<LongClickListPreference>(Key.LOG_LEVEL)
        logLevel?.dialogLayoutResource = R.layout.layout_loglevel_help
        logLevel?.onPreferenceChangeListener = restartListener
        logLevel?.setOnLongClickListener {
            if (context == null) return@setOnLongClickListener true

            val view = EditText(context).apply {
                inputType = EditorInfo.TYPE_CLASS_NUMBER
                var size = DataStore.logBufSize
                if (size == 0) size = 50
                setText(size.toString())
            }

            MaterialAlertDialogBuilder(requireContext()).setTitle("Log buffer size (kb)")
                .setView(view)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    DataStore.logBufSize = view.text.toString().trim().toIntOrNull() ?: 50
                    if (DataStore.logBufSize <= 0) DataStore.logBufSize = 50
                    restartListener.onPreferenceChange(logLevel, DataStore.logLevel)
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }

        globalCustomConfig = findPreference(Key.GLOBAL_CUSTOM_CONFIG)
        globalCustomConfig?.useConfigStore(Key.GLOBAL_CUSTOM_CONFIG)
    }

    private fun bindRoutes() {
        findPreference<Preference>(Key.IPV6_MODE)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.BYPASS_LAN)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.BYPASS_LAN_IN_CORE)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.TRAFFIC_SNIFFING)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.RESOLVE_DESTINATION)?.onPreferenceChangeListener = reloadListener

        findPreference<Preference>(Key.RULES_PROVIDER)?.onPreferenceChangeListener = reloadListener
    }

    private fun bindDns() {
        val remoteDnsPref = findPreference<EditTextPreference>(Key.REMOTE_DNS)
        remoteDnsPref?.onPreferenceChangeListener = reloadListener

        val directDnsPref = findPreference<EditTextPreference>(Key.DIRECT_DNS)
        directDnsPref?.onPreferenceChangeListener = reloadListener

        findPreference<Preference>("domain_strategy_for_remote")?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>("domain_strategy_for_direct")?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>("domain_strategy_for_server")?.onPreferenceChangeListener = reloadListener

        findPreference<Preference>(Key.ENABLE_DNS_ROUTING)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.ENABLE_FAKEDNS)?.onPreferenceChangeListener = reloadListener

    }

    private fun bindInbound() {
        mixedPort = findPreference(Key.MIXED_PORT)!!
        mixedPort.setOnBindEditTextListener(EditTextPreferenceModifiers.Port)
        mixedPort.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.ALLOW_ACCESS)?.onPreferenceChangeListener = reloadListener
        findPreference<Preference>(Key.APPEND_HTTP_PROXY)?.onPreferenceChangeListener = reloadListener
        updateInbound()
    }

    private fun updateInbound(mode: String = DataStore.serviceMode) {
        findPreference<Preference>(Key.APPEND_HTTP_PROXY)?.isEnabled =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mode == Key.MODE_VPN
    }

    class ListSummaryProvider(
        private val maxLines: Int,
    ) : Preference.SummaryProvider<EditTextPreference> {

        override fun provideSummary(preference: EditTextPreference): CharSequence {
            val lines = preference.text.orEmpty()
                .lineSequence()
                .filter { it.isNotBlank() }
                .toList()
            if (lines.isEmpty()) {
                return preference.context.getString(androidx.preference.R.string.not_set)
            }
            return if (lines.size > maxLines) {
                lines.take(maxLines).joinToString("\n", postfix = "\n...")
            } else {
                lines.joinToString("\n")
            }
        }
    }
}

class VersionPreference(context: android.content.Context, attrs: android.util.AttributeSet) :
    Preference(context, attrs) {
    var openAbout: (() -> Boolean)? = null
    init { title = "nemubox   " + io.nekohasekai.sagernet.BuildConfig.VERSION_NAME }
    override fun onBindViewHolder(holder: androidx.preference.PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val row = holder.itemView
        row.contentDescription = title.toString() + " · " + context.getString(R.string.glass_about)
        row.setOnLongClickListener { openAbout?.invoke() == true }
    }
}
