package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.ui.settings.enableMultiLineTitles

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.SwitchPreferenceCompat
import androidx.preference.TwoStatePreference
import io.nekohasekai.sagernet.Action
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.FixedLinearLayoutManager
import io.nekohasekai.sagernet.ktx.dp2px
import io.nekohasekai.sagernet.ktx.needReload
import io.nekohasekai.sagernet.utils.AppLocale
import io.nekohasekai.sagernet.utils.Theme
import io.nekohasekai.sagernet.utils.UiScaleManager
import moe.matsuri.nb4a.ui.ColorPickerPreference
import moe.matsuri.nb4a.ui.SimpleMenuPreference
import moe.matsuri.nb4a.ui.TelegramGroupedPreferenceDecoration

class AppearanceSettingsFragment : PreferenceFragmentCompat() {

    private lateinit var notificationPermission: Preference

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.layoutManager = FixedLinearLayoutManager(listView)
        setDivider(null)
        setDividerHeight(0)
        listView.clipToPadding = false
        listView.setPadding(0, dp2px(8), 0, dp2px(120))
        view.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        TelegramGroupedPreferenceDecoration.applyTo(listView)
        io.nekohasekai.sagernet.ui.SettingsPositions.attach(this)
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.preferenceDataStore = DataStore.configurationStore
        setPreferencesFromResource(R.xml.settings_appearance, rootKey)
        findPreference<Preference>("nav_wallpapers")?.setOnPreferenceClickListener {
            (activity as? MainActivity)?.displayFragmentWithId(R.id.nav_wallpapers)
            true
        }
        findPreference<Preference>("dockPaletteSettings")?.setOnPreferenceClickListener {
            if (childFragmentManager.findFragmentByTag("dockPalette") == null) {
                DockPaletteDialog().show(childFragmentManager, "dockPalette")
            }
            true
        }
        findPreference<Preference>("nemuFontSettings")?.apply {
            val selection = NemuFonts.current(requireContext())
            summary = if (selection.all { it.resource == 0 }) getString(R.string.nemu_font_desc)
                else selection.joinToString(" · ") { it.label }
            setOnPreferenceClickListener {
                if (childFragmentManager.findFragmentByTag("fonts") == null) {
                    FontStyleDialog().show(childFragmentManager, "fonts")
                }
                true
            }
        }
        preferenceScreen.enableMultiLineTitles()
        tintPreferenceIcons(preferenceScreen, Theme.resolveReadableThemeColor(requireContext(), Theme.getPrimaryColor(requireContext()), minimumContrast = 3.0))



        val profileTrafficStatistics =
            findPreference<SwitchPreferenceCompat>(Key.PROFILE_TRAFFIC_STATISTICS)
        val speedInterval = findPreference<SimpleMenuPreference>(Key.SPEED_INTERVAL)
        if (profileTrafficStatistics != null && speedInterval != null) {
            profileTrafficStatistics.isEnabled = speedInterval.value.toString() != "0"
            speedInterval.setOnPreferenceChangeListener { _, newValue ->
                profileTrafficStatistics.isEnabled = newValue.toString() != "0"
                needReload()
                true
            }
        }

        findPreference<Preference>("uiScaleSettings")?.apply {
            summary = UiScaleManager.formatSummary()
            setOnPreferenceClickListener {
                startActivity(Intent(requireContext(), UiScaleSettingsActivity::class.java))
                true
            }
        }

        val appTheme = findPreference<ColorPickerPreference>(Key.APP_THEME)
        appTheme?.setOnPreferenceChangeListener { _, newValue ->
            DataStore.appTheme = (newValue as Number).toInt()
            Theme.applyNightTheme()
            (activity as? ThemedActivity)?.requestRecreateOnce() ?: activity?.recreate()
            true
        }

        val appLanguage = findPreference<SimpleMenuPreference>(Key.APP_LANGUAGE)
        appLanguage?.setOnPreferenceChangeListener { _, newValue ->
            AppLocale.apply(newValue as String)
            true
        }

        findPreference<TwoStatePreference>("showDirectSpeed")?.setOnPreferenceChangeListener { _, newValue ->
            DataStore.showDirectSpeed = newValue as Boolean
            needReload()
            needReload()
            true
        }

        findPreference<TwoStatePreference>("showGroupInNotification")?.setOnPreferenceChangeListener { _, newValue ->
            DataStore.showGroupInNotification = newValue as Boolean
            needReload()
            true
        }

        notificationPermission = findPreference("notificationPermission")!!
        notificationPermission.setOnPreferenceClickListener {
            openNotificationSettings()
            true
        }
    }

    override fun onResume() {
        super.onResume()
        findPreference<Preference>("uiScaleSettings")?.summary = UiScaleManager.formatSummary()
        if (::notificationPermission.isInitialized) {
            notificationPermission.setSummary(
                if (NotificationManagerCompat.from(requireContext()).areNotificationsEnabled()) {
                    R.string.notification_permission_allowed
                } else {
                    R.string.notification_permission_blocked
                }
            )
        }
    }

    private fun openNotificationSettings() {
        val context = requireContext()
        val app = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        val intent = if (Build.VERSION.SDK_INT >= 26) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        } else {
            app
        }
        for (candidate in listOf(intent, app)) {
            try {
                startActivity(candidate)
                return
            } catch (_: Exception) {}
        }
    }

    private fun tintPreferenceIcons(group: PreferenceGroup, color: Int) {
        for (i in 0 until group.preferenceCount) {
            val pref = group.getPreference(i)
            if (pref is PreferenceGroup) {
                tintPreferenceIcons(pref, color)
            } else {
                pref.icon?.let { icon ->
                    val tinted = icon.mutate()
                    DrawableCompat.setTint(tinted, color)
                    pref.icon = tinted
                }
            }
        }
    }

    companion object {
        const val ARG_TITLE = "title"
    }
}
