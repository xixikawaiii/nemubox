package io.nekohasekai.sagernet.ui

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.aidl.TrafficData
import io.nekohasekai.sagernet.database.*
import io.nekohasekai.sagernet.databinding.LayoutGlobeBinding
import io.nekohasekai.sagernet.widget.ListListener
import kotlinx.coroutines.*

class GlobeFragment : ToolbarFragment(R.layout.layout_globe), GroupManager.Listener, ProfileManager.Listener {
    private var ui: LayoutGlobeBinding? = null
    private val prefs get() = requireContext().getSharedPreferences("planet_choices", Context.MODE_PRIVATE)
    private var start: Place? = null
    private var targets = NodeMap(emptyList(), null)
    private var key: Connection? = null
    private var loader: Job? = null
    private var watch: Job? = null
    private var oldLight = false
    private var ttl = 3000L
    private var dialog: androidx.appcompat.app.AlertDialog? = null

    private data class Connection(val selected: Long, val running: Long, val leaf: Long, val online: Boolean) {
        val id get() = if (online && selected == running && running > 0) leaf.takeIf { it > 0 } ?: running else 0L
    }

    private fun current(): Connection {
        val id = DataStore.currentProfile
        val leaf = 0L
        return Connection(DataStore.selectedProxy, id, leaf, DataStore.serviceState.connected)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = LayoutGlobeBinding.bind(view)
        ui = b
        ViewCompat.setOnApplyWindowInsetsListener(view, ListListener)
        toolbar.setTitle(R.string.glass_globe_title)
        toolbar.setTitleTextColor(Color.WHITE)
        toolbar.setBackgroundColor(Color.TRANSPARENT)
        b.planetFromButton.setOnClickListener { chooseOrigin() }
        b.planetToButton.setOnClickListener { showRegions() }
    }

    override fun onResume() {
        super.onResume()
        val window = requireActivity().window
        val controller = WindowCompat.getInsetsController(window,window.decorView)
        oldLight = controller.isAppearanceLightStatusBars
        controller.isAppearanceLightStatusBars = false
        ProfileManager.addListener(this)
        GroupManager.addListener(this)
        reload()
        watch = viewLifecycleOwner.lifecycleScope.launch {
            while (isActive) {
                delay(1500)
                if (loader?.isActive != true && withContext(Dispatchers.IO) { current() } != key) connectionChanged()
            }
        }
    }

    override fun onPause() {
        ProfileManager.removeListener(this)
        GroupManager.removeListener(this)
        watch?.cancel()
        loader?.cancel()
        val window = requireActivity().window
        WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars = oldLight
        super.onPause()
    }

    override fun onDestroyView() {
        dialog?.dismiss()
        dialog = null
        ui = null
        start = null
        key = null
        targets = NodeMap(emptyList(),null)
        super.onDestroyView()
    }

    private suspend fun changed() = withContext(Dispatchers.Main.immediate) {
        if (isResumed && ui != null) reload(200)
    }
    override suspend fun onAdd(profile: ProxyEntity) = changed()
    override suspend fun onUpdated(data: List<TrafficData>) = Unit
    override suspend fun onUpdated(profile: ProxyEntity, noTraffic: Boolean) = changed()
    override suspend fun onRemoved(groupId: Long, profileId: Long) = changed()
    override suspend fun groupAdd(group: ProxyGroup) = changed()
    override suspend fun groupUpdated(group: ProxyGroup) = changed()
    override suspend fun groupRemoved(groupId: Long) = changed()
    override suspend fun groupUpdated(groupId: Long) = changed()

    internal fun connectionChanged() {
        if (!isResumed || ui == null) return
        key = null
        targets = targets.copy(current = null)
        ui?.planet?.traffic(0,0,0)
        display()
        reload()
    }

    private fun reload(wait: Long = 0) {
        val assets = requireContext().assets
        val saved = prefs.getString("city",null)
        loader?.cancel()
        loader = viewLifecycleOwner.lifecycleScope.launch {
            delay(wait)
            val snapshot = withContext(Dispatchers.IO) {
                PlanetAtlas.load(assets)
                PlanetAtlas.prepareFallback(assets)
                val regions = PlanetAtlas.regions
                val state = current()
                val groups = SagerDatabase.groupDao.allGroups()
                    .mapTo(hashSetOf()) { it.id }
                val nodes = SagerDatabase.proxyDao.getAll().asSequence().filter { it.groupId in groups }.map { node ->
                    ensureActive()
                    node.id to runCatching { node.requireBean().name.orEmpty() }.getOrDefault("")
                }
                val result = regions.collect(nodes,state.id)
                val interval = (DataStore.speedInterval * 2L + 500L).coerceIn(2000L,15000L)
                if (current() == state) Triple(state,result,interval) else null
            }
            if (snapshot == null) { connectionChanged(); return@launch }
            key = snapshot.first
            targets = snapshot.second
            ttl = snapshot.third
            if (start == null) start = PlanetAtlas.regions.origins.find { it.key == saved } ?: PlanetAtlas.regions.china
            display()
        }
    }

    private fun showRegions() {
        if (start == null) return
        val regions = PlanetAtlas.regions
        val places = targets.places.sortedBy { regions.fullName(it) }
        val builder = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.planet_list)
            .setNegativeButton(android.R.string.cancel,null)
        if (places.isEmpty()) builder.setMessage(R.string.planet_empty)
        else builder.setItems(places.map { regions.fullName(it) }.toTypedArray()) { _, index ->
            ui?.planet?.focus(places[index])
        }
        dialog = builder.show()
    }

    private fun chooseOrigin() {
        if (start == null) return
        val ctx = requireContext()
        fun px(n: Int) = (n * resources.displayMetrics.density).toInt()
        val input = EditText(ctx).apply {
            setSingleLine()
            setHint(R.string.planet_search)
        }
        val list = ListView(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20),px(6),px(20),0)
            addView(input, LinearLayout.LayoutParams(-1,-2))
            addView(list, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * .45).toInt()))
        }
        var results = emptyList<Place>()
        fun search(raw: String) {
            val s = raw.trim().removeSuffix("市")
            results = PlanetAtlas.regions.origins.filter {
                s.isBlank() || it.chinese.contains(s) || it.english.contains(s,true)
            }
            list.adapter = ArrayAdapter(ctx,android.R.layout.simple_list_item_1,results.map { it.name })
        }
        search("")
        input.doAfterTextChanged { search(it?.toString().orEmpty()) }
        dialog = MaterialAlertDialogBuilder(ctx).setTitle(R.string.planet_city).setView(box)
            .setNegativeButton(android.R.string.cancel,null).show()
        list.setOnItemClickListener { _, _, position, _ ->
            val chosen = results.getOrNull(position) ?: return@setOnItemClickListener
            dialog?.dismiss()
            prefs.edit().putString("city",chosen.key).apply()
            start = chosen
            display()
        }
    }

    internal fun traffic(tx: Long, rx: Long) {
        if (isResumed && targets.current != null) ui?.planet?.traffic(tx,rx,ttl)
    }

    private fun display() {
        val b = ui ?: return
        val from = start ?: return
        val regions = PlanetAtlas.regions
        b.planetFrom.text = regions.fullName(from)
        val status = when {
            key == null -> R.string.planet_switch
            key?.online == false -> R.string.planet_offline
            key?.id == 0L -> R.string.planet_switch
            else -> R.string.planet_unknown
        }
        b.planetTo.text = targets.current?.let { regions.fullName(it) } ?: getString(status)
        b.planet.route(from, targets.current, targets.places)
        b.planetInfo.setText(if (targets.places.isEmpty()) R.string.planet_empty else R.string.planet_hint)
    }
}
