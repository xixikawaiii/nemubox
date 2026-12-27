package io.nekohasekai.sagernet.ui

import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.ProxyEntity
import org.json.JSONArray

/** A bookmark points at a Room identity, never a copy of a server or its credentials. */
internal object FavoriteNodes {
    private val prefs by lazy { SagerNet.application.getSharedPreferences("nemubox_favorites", 0) }
    private val keys by lazy { prefs.getStringSet("nodes", emptySet()).orEmpty().toMutableSet() }
    internal fun key(node: ProxyEntity) = "${node.groupId}:${node.id}"

    @Synchronized fun contains(node: ProxyEntity) = key(node) in keys
    @Synchronized fun toggle(node: ProxyEntity): Boolean {
        val added = toggleKey(keys, key(node))
        prefs.edit().putStringSet("nodes", keys.toSet()).apply()
        return added
    }

    @Synchronized fun ids() = keys.mapNotNull { it.substringAfter(':').toLongOrNull() }
    @Synchronized fun export(profiles: List<ProxyEntity>) =
        JSONArray(profiles.map(::key).filter { it in keys })

    @Synchronized fun restore(profiles: List<ProxyEntity>, saved: JSONArray?) {
        val restored = restoredKeys(profiles, saved)
        keys.clear()
        keys.addAll(restored)
        prefs.edit().putStringSet("nodes", keys.toSet()).commit()
    }

    internal fun toggleKey(values: MutableSet<String>, id: String): Boolean {
        if (values.add(id)) return true
        values.remove(id)
        return false
    }

    internal fun restoredKeys(profiles: List<ProxyEntity>, saved: JSONArray?): Set<String> {
        val valid = profiles.map(::key).toHashSet()
        val result = mutableSetOf<String>()
        for (i in 0 until (saved?.length() ?: 0)) {
            val k = saved?.optString(i) ?: continue
            if (k in valid) result.add(k)
        }
        return result
    }
}
