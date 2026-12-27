package io.nekohasekai.sagernet.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.RemoteException
import android.os.SystemClock
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import androidx.activity.addCallback
import androidx.annotation.IdRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import io.nekohasekai.sagernet.ui.motion.SmoothMotion
import io.nekohasekai.sagernet.ui.motion.SmoothMotion.attachSmoothPress
import io.nekohasekai.sagernet.ui.motion.SmoothMotion.showSmooth
import io.nekohasekai.sagernet.BuildConfig
import io.nekohasekai.sagernet.GroupType
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.aidl.ISagerNetService
import io.nekohasekai.sagernet.aidl.SpeedDisplayData
import io.nekohasekai.sagernet.aidl.TrafficData
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.bg.SagerConnection
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.GroupManager
import io.nekohasekai.sagernet.database.ProfileManager
import libcore.Libcore
import io.nekohasekai.sagernet.database.ProxyGroup
import io.nekohasekai.sagernet.database.SubscriptionBean
import io.nekohasekai.sagernet.database.preference.OnPreferenceDataStoreChangeListener
import io.nekohasekai.sagernet.databinding.LayoutMainBinding
import io.nekohasekai.sagernet.utils.Theme
import io.nekohasekai.sagernet.fmt.AbstractBean
import io.nekohasekai.sagernet.fmt.KryoConverters
import io.nekohasekai.sagernet.fmt.PluginEntry
import io.nekohasekai.sagernet.group.GroupInterfaceAdapter
import io.nekohasekai.sagernet.group.GroupUpdater
import io.nekohasekai.sagernet.ktx.deduplicateProxies
import io.nekohasekai.sagernet.ktx.getColorAttr
import io.nekohasekai.sagernet.ktx.alert
import io.nekohasekai.sagernet.ktx.isPlay
import io.nekohasekai.sagernet.ktx.isPreview
import io.nekohasekai.sagernet.ktx.launchCustomTab
import io.nekohasekai.sagernet.ktx.onMainDispatcher
import io.nekohasekai.sagernet.ktx.parseProxies
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.ktx.runOnDefaultDispatcher
import io.nekohasekai.sagernet.ktx.runOnMainDispatcher
import io.nekohasekai.sagernet.ui.MessageStore
import io.nekohasekai.sagernet.ktx.Logs
import moe.matsuri.nb4a.utils.Util

class MainActivity : ThemedActivity(),
    SagerConnection.Callback, OnPreferenceDataStoreChangeListener {

    internal val nodeStats by lazy { io.nekohasekai.sagernet.widget.NodeStats(this) }
    lateinit var binding: LayoutMainBinding
    private lateinit var dock: GlassNavigation
    internal fun refreshDockColors() {
        if (::dock.isInitialized) dock.refreshPalette()
    }
    private var settingsReturn: androidx.fragment.app.Fragment.SavedState? = null
    private var currentMainFragment: ToolbarFragment? = null
    private var lastFabClickElapsedMs = 0L
    private var stateSyncJob: Job? = null
    private var isMainResumed: Boolean = false
    private var pendingReloadSnackbar: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The node list and wallpaper draw through the system gesture area; keep the handle visible.
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.navigationBarDividerColor = Color.TRANSPARENT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        MessageStore.setCurrentActivity(this)

        binding = LayoutMainBinding.inflate(layoutInflater)
        binding.fab.initProgress(binding.fabProgress)
        io.nekohasekai.sagernet.ui.motion.SmoothMotion.run {
            binding.fab.attachSmoothPress(0.92f)
        }
        dock = GlassNavigation(this, binding)
        setContentView(binding.root)

        if (savedInstanceState == null) {
            displayFragmentWithId(R.id.nav_configuration)
        } else {
            currentMainFragment =
                supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            dock.select(currentMainFragment, false)
        }
        onBackPressedDispatcher.addCallback {
            if (binding.menuScrimOverlay?.visibility == View.VISIBLE) {
                hideMenuScrim()
                val fragment = supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
                if (fragment?.isToolbarInitialized == true) {
                    try {
                        fragment.toolbar.dismissPopupMenus()
                    } catch (_: Throwable) {}
                }
                return@addCallback
            }
            val fragment = supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
            if (fragment?.onBackPressed() == true) return@addCallback
            if (fragment is ConfigurationFragment) {
                moveTaskToBack(true)
            } else if (fragment !is SettingsFragment && fragment !is GroupFragment && fragment !is GlobeFragment) {
                displayFragmentWithId(R.id.nav_settings)
            } else {
                displayFragmentWithId(R.id.nav_configuration)
            }
        }

        binding.fab.setOnClickListener {
            val now = SystemClock.elapsedRealtime()
            if (now - lastFabClickElapsedMs < 400L) return@setOnClickListener
            lastFabClickElapsedMs = now

            if (DataStore.hapticFeedback) it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
            val state = DataStore.serviceState
            when {

                state == BaseService.State.Stopping -> {
                    SagerNet.stopService()
                    resyncServiceStateAsync()
                }
                state.canStop -> {
                    SagerNet.stopService()
                    if (connection.service == null) {
                        changeState(BaseService.State.Stopped, animate = true)
                        connection.disconnect(this)
                        connection.connect(this, this)
                    } else {
                        resyncServiceStateAsync(initialDelayMs = 300L)
                    }
                }
                else -> connect.launch(null)
            }
        }
        changeState(
            BaseService.State.Idle,
            animate = false,
            animateControls = false,
        )
        connection.connect(this, this)
        DataStore.configurationStore.registerChangeListener(this)
        GroupManager.userInterface = GroupInterfaceAdapter(this)

        if (intent?.action == Intent.ACTION_VIEW) {
            onNewIntent(intent)
        }


        // sdk 33 notification
        if (Build.VERSION.SDK_INT >= 33) {
            val checkPermission =
                ContextCompat.checkSelfPermission(this@MainActivity, POST_NOTIFICATIONS)
            if (checkPermission != PackageManager.PERMISSION_GRANTED) {
                //动态申请
                ActivityCompat.requestPermissions(
                    this@MainActivity, arrayOf(POST_NOTIFICATIONS), 0
                )
            }
        }

        val isPreRelease = isPreview && (BuildConfig.PRE_VERSION_NAME.contains("preview", true) || BuildConfig.PRE_VERSION_NAME.contains("beta", true) || BuildConfig.PRE_VERSION_NAME.contains("alpha", true))
        if (savedInstanceState == null && isPreRelease && DataStore.previewHintDismissedVersion != BuildConfig.PRE_VERSION_NAME) {
            MaterialAlertDialogBuilder(this)
                .setTitle(BuildConfig.PRE_VERSION_NAME)
                .setMessage(R.string.preview_version_hint)
                .setPositiveButton(android.R.string.ok, null)
                .setNeutralButton(R.string.preview_hint_dont_show_again) { _, _ ->
                    DataStore.previewHintDismissedVersion = BuildConfig.PRE_VERSION_NAME
                }
                .showSmooth()
        }
    }

    override fun onResume() {
        super.onResume()
        isMainResumed = true
        MessageStore.setCurrentActivity(this)

        if (DataStore.hideFromRecentApps) {
            applyHideFromRecentApps(DataStore.hideFromRecentApps)
        }

        checkClipboardOnResume()
        nodeStats.refreshDisplay()
        resyncServiceStateAsync()
        flushPendingReloadSnackbarIfNeeded()
    }

    override fun onPause() {
        isMainResumed = false
        super.onPause()
    }

    private fun flushPendingReloadSnackbarIfNeeded() {
        if (!pendingReloadSnackbar) return
        pendingReloadSnackbar = false
        if (!DataStore.serviceState.canStop) return
        binding.coordinator.post {
            if (isDestroyed || isFinishing || !isMainResumed || !DataStore.serviceState.canStop) return@post
            snackbar(getString(R.string.need_reload)).setAction(R.string.apply) {
                SagerNet.reloadService()
            }.show()
        }
    }

    private var lastPromptedClipboard: String = ""

    private fun checkClipboardOnResume() {
        try {
            val text = SagerNet.getClipboardText().trim()
            if (text.isBlank() || text == lastPromptedClipboard || text.length < 8) return
            val looksLikeProxy = text.startsWith("vless://", ignoreCase = true) ||
                    text.startsWith("splithttp://", ignoreCase = true) ||
                    text.startsWith("vmess://", ignoreCase = true) ||
                    text.startsWith("ss://", ignoreCase = true) ||
                    text.startsWith("trojan://", ignoreCase = true) ||
                    text.startsWith("hysteria://", ignoreCase = true) ||
                    text.startsWith("hysteria2://", ignoreCase = true) ||
                    text.startsWith("hy2://", ignoreCase = true) ||
                    text.startsWith("tuic://", ignoreCase = true) ||
                    text.startsWith("anytls://", ignoreCase = true) ||
                    text.startsWith("mierus://", ignoreCase = true) ||
                    text.startsWith("wireguard://", ignoreCase = true) ||
                    text.startsWith("sn://", ignoreCase = true) ||
                    text.startsWith("clash://", ignoreCase = true)

            if (!looksLikeProxy) return
            lastPromptedClipboard = text

            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(R.string.action_import)
                .setMessage(R.string.import_clipboard_prompt)
                .setPositiveButton(R.string.action_import) { _, _ ->
                    runOnDefaultDispatcher {
                        try {
                            val rawProxies = io.nekohasekai.sagernet.group.RawUpdater.parseRaw(text)
                            val currentGroup = DataStore.currentGroup()
                            val targetId = DataStore.selectedGroupForImport()
                            val targetGroup = io.nekohasekai.sagernet.database.SagerDatabase.groupDao.getById(targetId)
                            val shouldDeduplicate = (targetGroup?.subscription?.deduplication == true) || (currentGroup.subscription?.deduplication == true)
                            val proxies = if (shouldDeduplicate) rawProxies?.deduplicateProxies() else rawProxies
                            if (!proxies.isNullOrEmpty()) {
                                proxies.forEach { profile ->
                                    ProfileManager.createProfile(targetId, profile)
                                }
                                onMainDispatcher {
                                    displayFragmentWithId(R.id.nav_configuration)
                                    snackbar(resources.getQuantityString(R.plurals.added, proxies.size, proxies.size)).show()
                                }
                            }
                        } catch (e: io.nekohasekai.sagernet.ktx.SubscriptionFoundException) {
                            if (e.link.startsWith("sn://")) {
                                importSubscription(android.net.Uri.parse(e.link))
                            } else {
                                onMainDispatcher {
                                    val subscriptionLink = android.net.Uri.parse(e.link).getQueryParameter("url") ?: e.link
                                    startActivity(Intent(this@MainActivity, GroupSettingsActivity::class.java).apply {
                                        putExtra(GroupSettingsActivity.EXTRA_FROM_CLIPBOARD, true)
                                        putExtra(GroupSettingsActivity.EXTRA_GROUP_SUBSCRIPTION_LINK, subscriptionLink)
                                    })
                                }
                            }
                        } catch (e: Exception) {
                            io.nekohasekai.sagernet.ktx.Logs.w(e)
                            onMainDispatcher {
                                snackbar(e.readableMessage).show()
                            }
                        }
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .showSmooth()
        } catch (e: Exception) {
            io.nekohasekai.sagernet.ktx.Logs.w(e)
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        val restoredFragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        if (restoredFragment != null && restoredFragment !== currentMainFragment) {
            currentMainFragment = restoredFragment
            dock.select(restoredFragment, false)
        }
    }

    fun applyHideFromRecentApps(hide: Boolean) {
        try {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val tasks = activityManager.appTasks
            if (tasks.isNotEmpty()) {
                val task = tasks[0]
                task.setExcludeFromRecents(hide)
            }
        } catch (e: Exception) {
            Logs.w("Failed to set excludeFromRecents: ${e.message}")
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        val uri = intent.data ?: return

        runOnDefaultDispatcher {
            if (uri.scheme == "sn" && uri.host == "subscription" || uri.scheme == "clash") {
                importSubscription(uri)
            } else {
                importProfile(uri)
            }
        }
    }

    fun urlTest(): Int {
        if (!DataStore.serviceState.connected || connection.service == null) {
            error("not started")
        }
        return connection.service!!.urlTest()
    }

    suspend fun importSubscription(uri: Uri) {
        val group: ProxyGroup

        val url = uri.getQueryParameter("url")
        if (!url.isNullOrBlank()) {
            group = ProxyGroup(type = GroupType.SUBSCRIPTION)
            val subscription = SubscriptionBean()
            group.subscription = subscription

            // cleartext format
            subscription.link = url
            group.name = uri.getQueryParameter("name")
        } else {
            val data = uri.encodedQuery.takeIf { !it.isNullOrBlank() } ?: return
            try {
                group = KryoConverters.deserialize(
                    ProxyGroup().apply { export = true }, Util.zlibDecompress(Util.b64Decode(data))
                ).apply {
                    export = false
                }
            } catch (e: Exception) {
                onMainDispatcher {
                    alert(e.readableMessage).show()
                }
                return
            }
        }

        val name = group.name.takeIf { !it.isNullOrBlank() } ?: group.subscription?.link
        ?: group.subscription?.token
        if (name.isNullOrBlank()) return

        if (group.name.isNullOrBlank()) group.name = name

        onMainDispatcher {

            displayFragmentWithId(R.id.nav_group)

            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.subscription_import)
                .setMessage(getString(R.string.subscription_import_message, name))
                .setPositiveButton(R.string.yes) { _, _ ->
                    runOnDefaultDispatcher {
                        finishImportSubscription(group)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()

        }

    }

    private suspend fun finishImportSubscription(subscription: ProxyGroup) {
        GroupManager.createGroup(subscription)
        GroupUpdater.startUpdate(subscription, true)
    }

    suspend fun importProfile(uri: Uri) {
        val profile = try {
            parseProxies(uri.toString()).getOrNull(0) ?: error(getString(R.string.no_proxies_found))
        } catch (e: Exception) {
            onMainDispatcher {
                alert(e.readableMessage).show()
            }
            return
        }

        onMainDispatcher {
            MaterialAlertDialogBuilder(this@MainActivity).setTitle(R.string.profile_import)
                .setMessage(getString(R.string.profile_import_message, profile.displayName()))
                .setPositiveButton(R.string.yes) { _, _ ->
                    runOnDefaultDispatcher {
                        finishImportProfile(profile)
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

    }

    private suspend fun finishImportProfile(profile: AbstractBean) {
        val targetId = DataStore.selectedGroupForImport()

        ProfileManager.createProfile(targetId, profile)

        onMainDispatcher {
            displayFragmentWithId(R.id.nav_configuration)

            snackbar(resources.getQuantityString(R.plurals.added, 1, 1)).show()
        }
    }

    override fun missingPlugin(profileName: String, pluginName: String) {
        val pluginEntity = PluginEntry.find(pluginName)

        // unknown exe or neko plugin
        if (pluginEntity == null) {
            snackbar(getString(R.string.plugin_unknown, pluginName)).show()
            return
        }

        // official exe

        MaterialAlertDialogBuilder(this).setTitle(R.string.missing_plugin)
            .setMessage(
                getString(
                    R.string.profile_requiring_plugin, profileName, pluginEntity.displayName
                )
            )
            .setPositiveButton(R.string.action_download) { _, _ ->
                showDownloadDialog(pluginEntity)
            }
            .setNeutralButton(android.R.string.cancel, null)
            .showSmooth()
    }

    private fun showDownloadDialog(pluginEntry: PluginEntry) {
        var index = 0
        var playIndex = -1
        var fdroidIndex = -1

        val items = mutableListOf<String>()
        if (pluginEntry.downloadSource.playStore) {
            items.add(getString(R.string.install_from_play_store))
            playIndex = index++
        }
        if (pluginEntry.downloadSource.fdroid) {
            items.add(getString(R.string.install_from_fdroid))
            fdroidIndex = index++
        }

        items.add(getString(R.string.download))
        val downloadIndex = index

        MaterialAlertDialogBuilder(this).setTitle(pluginEntry.name)
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    playIndex -> launchCustomTab("https://play.google.com/store/apps/details?id=${pluginEntry.packageName}")
                    fdroidIndex -> launchCustomTab("https://f-droid.org/packages/${pluginEntry.packageName}/")
                    downloadIndex -> launchCustomTab(pluginEntry.downloadSource.downloadLink)
                }
            }
            .showSmooth()
    }

    fun isCurrentFragment(@IdRes id: Int): Boolean {
        val current = currentMainFragment
            ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
        return when (id) {
            R.id.nav_configuration -> current is ConfigurationFragment
            R.id.nav_group -> current is GroupFragment
            R.id.nav_route -> current is RouteFragment
            R.id.nav_settings -> current is SettingsFragment
            R.id.nav_dashboard -> current is WebviewFragment
            R.id.nav_tools -> current is ToolsFragment
            R.id.nav_logcat -> current is LogcatFragment
            R.id.nav_about -> current is AboutFragment
            R.id.nav_globe -> current is GlobeFragment
            R.id.nav_wallpapers -> current is WallpaperFragment
            else -> false
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    @SuppressLint("CommitTransaction")
    fun displayFragment(fragment: ToolbarFragment) {
        val hadPrevious = currentMainFragment != null
        val previous = currentMainFragment
        if (previous is SettingsFragment && previous.isAdded && fragment is WallpaperFragment) {
            settingsReturn = supportFragmentManager.saveFragmentInstanceState(previous)
        } else {
            if (fragment is SettingsFragment && previous is WallpaperFragment) {
                fragment.setInitialSavedState(settingsReturn)
            }
            settingsReturn = null
        }
        currentMainFragment = fragment
        val tx = supportFragmentManager.beginTransaction()
        if (hadPrevious && io.nekohasekai.sagernet.ui.motion.SmoothMotion.isEnabled()) {
            tx.setCustomAnimations(R.anim.smooth_page_enter, R.anim.smooth_page_exit)
        }
        tx.replace(R.id.fragment_holder, fragment)
            .commitAllowingStateLoss()
        dock.select(fragment, hadPrevious)
    }

    private fun refreshConfigurationProfileState() {
        val fragment = currentMainFragment
            ?: supportFragmentManager.findFragmentById(R.id.fragment_holder)
        (fragment as? ConfigurationFragment)?.refreshProfileState()
    }


    fun displayFragmentWithId(@IdRes id: Int): Boolean {
        when (id) {
            R.id.nav_configuration -> {
                displayFragment(ConfigurationFragment())
            }

            R.id.nav_group -> displayFragment(GroupFragment())
            R.id.nav_route -> displayFragment(RouteFragment())
            R.id.nav_settings -> displayFragment(SettingsFragment())
            R.id.nav_dashboard -> displayFragment(WebviewFragment())
            R.id.nav_apps -> {
                startActivity(Intent(this, AppManagerActivity::class.java))
                return false
            }
            R.id.nav_tools -> displayFragment(ToolsFragment())
            R.id.nav_logcat -> displayFragment(LogcatFragment())

            R.id.nav_globe -> displayFragment(GlobeFragment())
            R.id.nav_wallpapers -> displayFragment(WallpaperFragment())
            R.id.nav_about -> displayFragment(AboutFragment())

            else -> return false
        }
        return true
    }

    private var phaseJob: Job? = null
    private var renderedPhase: BaseService.State? = null

    private fun showServicePhase(state: BaseService.State, failed: Boolean) {
        if (renderedPhase == state && !failed) return
        val cancelling = !failed && renderedPhase == BaseService.State.Connecting
        renderedPhase = state
        phaseJob?.cancel()
        binding.servicePhase.visibility = View.GONE
        if (state != BaseService.State.Connecting && state != BaseService.State.Stopping) return
        phaseJob = lifecycleScope.launch {
            delay(350)
            val label = if (state == BaseService.State.Stopping) {
                if (cancelling) R.string.ui_canceling else R.string.ui_disconnecting
            } else {
                R.string.connecting
            }
            binding.servicePhase.setText(label)
            if (currentMainFragment is ConfigurationFragment) binding.servicePhase.visibility = View.VISIBLE
        }
    }

    private fun changeState(
        state: BaseService.State,
        msg: String? = null,
        animate: Boolean = false,
        animateControls: Boolean = animate,
    ) {
        val previousState = DataStore.serviceState
        DataStore.serviceState = state
        refreshConfigurationProfileState()

        showServicePhase(state, msg != null)
        binding.fab.changeState(state, previousState, animate)
        nodeStats.changeState(state)
        dock.stateChanged(state, animateControls)
        (currentMainFragment as? GlobeFragment)?.connectionChanged()
        if (msg != null) snackbar(getString(R.string.vpn_error, msg)).show()
    }

    override fun snackbarInternal(text: CharSequence): Snackbar {
        return Snackbar.make(binding.coordinator, text, Snackbar.LENGTH_LONG).apply {
            anchorView = binding.glassDock
            isAnchorViewLayoutListenerEnabled = true
            view.elevation = dp(16).toFloat()
        }
    }

    override fun stateChanged(state: BaseService.State, profileName: String?, msg: String?) {
        changeState(state, msg, true)
    }

    val connection = SagerConnection(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND, true)
    override fun onServiceConnected(service: ISagerNetService) = changeState(
        try {
            BaseService.State.values()[service.state]
        } catch (_: RemoteException) {
            BaseService.State.Idle
        }
    )

    override fun onServiceDisconnected() = changeState(BaseService.State.Idle)
    override fun onBinderDied() {
        changeState(BaseService.State.Idle, animate = false)
        connection.disconnect(this)
        connection.connect(this, this)
    }

    private fun resyncServiceStateAsync(initialDelayMs: Long = 0L) {
        stateSyncJob?.cancel()
        stateSyncJob = lifecycleScope.launch {
            if (initialDelayMs > 0L) delay(initialDelayMs)
            val svc = connection.service
            if (svc == null) {
                if (!isDestroyed && !isFinishing &&
                    (DataStore.serviceState.canStop || DataStore.serviceState == BaseService.State.Stopping)
                ) {
                    connection.disconnect(this@MainActivity)
                    connection.connect(this@MainActivity, this@MainActivity)
                    delay(400L)
                    if (!isDestroyed && !isFinishing && connection.service == null &&
                        (DataStore.serviceState.canStop || DataStore.serviceState == BaseService.State.Stopping)
                    ) {
                        changeState(BaseService.State.Stopped, animate = false)
                    }
                }
                return@launch
            }
            val stateDone = CompletableDeferred<BaseService.State?>()
            CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                stateDone.complete(
                    runCatching {
                        val states = BaseService.State.values()
                        states.getOrElse(svc.state) { BaseService.State.Idle }
                    }.getOrNull()
                )
            }
            val liveState = withTimeoutOrNull(1500L) { stateDone.await() }
            if (!isDestroyed && !isFinishing && liveState != null && liveState != DataStore.serviceState) {
                changeState(liveState, animate = false)
            }
        }
    }

    private val connect = registerForActivityResult(VpnRequestActivity.StartService()) {
        if (it) snackbar(R.string.vpn_permission_denied).show()
    }

    // may NOT called when app is in background
    // ONLY do UI update here, write DB in bg process
    override fun cbSpeedUpdate(stats: SpeedDisplayData) {
        nodeStats.updateSpeed(stats.txRateProxy, stats.rxRateProxy)
        runOnUiThread { (currentMainFragment as? GlobeFragment)?.traffic(stats.txRateProxy, stats.rxRateProxy) }
    }

    override fun cbTrafficUpdate(data: TrafficData) {
        runOnDefaultDispatcher { ProfileManager.postUpdate(listOf(data)) }
    }

    override fun cbSelectorUpdate(id: Long) {
        val old = DataStore.selectedProxy
        if (old != id) {
            DataStore.selectedProxy = id
        }
        DataStore.currentProfile = id
        runOnUiThread { (currentMainFragment as? GlobeFragment)?.connectionChanged() }
        refreshConfigurationProfileState()
        nodeStats.showNode(id)
        runOnDefaultDispatcher {
            ProfileManager.postUpdate(old, true)
            ProfileManager.postUpdate(id, true)
        }

        nodeStats.testConnection(silent = true)
    }

    override fun onPreferenceDataStoreChanged(store: PreferenceDataStore, key: String) {
        runOnMainDispatcher {
            if (isDestroyed || isFinishing) return@runOnMainDispatcher
            when (key) {
                Key.SERVICE_MODE -> onBinderDied()
                Key.PROFILE_ID -> {
                    refreshConfigurationProfileState()
                    nodeStats.showNode(DataStore.selectedProxy)
                    runOnDefaultDispatcher {
                    }
                    nodeStats.resetAutoTestBackoff()
                    if (DataStore.serviceState.connected) {
                        val switchPending = DataStore.selectedProxy > 0L && DataStore.selectedProxy != DataStore.currentProfile
                        if (switchPending) {
                            nodeStats.resetForPendingSwitch()
                        } else {

                            nodeStats.testConnection(silent = true)
                        }
                    }
                }

                Key.PROXY_APPS, Key.BYPASS_MODE, Key.INDIVIDUAL -> {
                    if (DataStore.serviceState.canStop) {
                        if (isMainResumed) {
                            snackbar(getString(R.string.need_reload)).setAction(R.string.apply) {
                                SagerNet.reloadService()
                            }.show()
                        } else {
                            pendingReloadSnackbar = true
                        }
                    }
                }

            }
        }
    }

    override fun onStart() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_FOREGROUND)
        super.onStart()
    }

    override fun onStop() {
        connection.updateConnectionId(SagerConnection.CONNECTION_ID_MAIN_ACTIVITY_BACKGROUND)
        super.onStop()
    }

    override fun onDestroy() {
        super.onDestroy()
        GroupManager.userInterface = null
        DataStore.configurationStore.unregisterChangeListener(this)
        connection.disconnect(this)
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent?): Boolean {
        if (ev != null && ::dock.isInitialized) dock.observeTouch(ev)
        return super.dispatchTouchEvent(ev)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (super.onKeyDown(keyCode, event)) return true

        val fragment =
            supportFragmentManager.findFragmentById(R.id.fragment_holder) as? ToolbarFragment
        return fragment != null && fragment.onKeyDown(keyCode, event)
    }

    private var activeMenuToken: Any? = null

    fun showMenuScrim(token: Any? = null, onScrimClick: (() -> Unit)? = null) {
        val scrim = binding.menuScrimOverlay ?: return
        activeMenuToken = token ?: Any()
        scrim.visibility = View.VISIBLE
        scrim.animate().cancel()
        scrim.animate().alpha(1f).setDuration(200).start()
        scrim.setOnClickListener {
            onScrimClick?.invoke()
            hideMenuScrim(token)
        }
    }

    fun hideMenuScrim(token: Any? = null) {
        moe.matsuri.nb4a.ui.MenuScrimHelper.dismissActive()
        if (token != null && activeMenuToken != null && token != activeMenuToken) {
            return
        }
        activeMenuToken = null
        val scrim = binding.menuScrimOverlay ?: return
        scrim.animate().cancel()
        scrim.animate().alpha(0f).setDuration(200).withEndAction {
            if (activeMenuToken == null) {
                scrim.visibility = View.GONE
                scrim.setOnClickListener(null)
            }
        }.start()
    }

}
