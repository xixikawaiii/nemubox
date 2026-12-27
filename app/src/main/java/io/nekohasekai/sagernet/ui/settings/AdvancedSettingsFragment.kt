package io.nekohasekai.sagernet.ui.settings

import android.os.Bundle
import androidx.preference.Preference
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R

class AdvancedSettingsFragment : BaseSettingsPreferenceFragment() {
    override val preferenceResId = R.xml.settings_advanced
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        for (key in listOf(Key.ENABLE_CLASH_API, Key.NETWORK_CHANGE_RESET_CONNECTIONS,
            Key.WAKE_RESET_CONNECTIONS, Key.GLOBAL_ALLOW_INSECURE,
            Key.ALLOW_INSECURE_ON_REQUEST, Key.APP_TLS_VERSION)) {
            findPreference<Preference>(key)?.onPreferenceChangeListener = reloadListener
        }
    }
}
