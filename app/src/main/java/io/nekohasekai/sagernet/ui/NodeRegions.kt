package io.nekohasekai.sagernet.ui

import java.text.Normalizer
import java.util.Locale

internal data class Place(
    val code: String, val english: String, val chinese: String, val point: GeoPoint, val population: Int
) {
    val name get() = if (Locale.getDefault().language == "zh") chinese else english
    val key get() = "$code/$english/${point.lat}/${point.lon}"
}

internal data class NodeMap(val places: List<Place>, val current: Place?)

/** Only read local, user-visible node names. Do not geocode servers, IPs or the user's device. */
internal class NodeRegions(countries: List<Place>, cities: List<Place>) {
    private val country = countries.filter { it.code.matches(Regex("[A-Z]{2}")) }.associateBy { it.code }
    val china = country.getValue("CN")
    val origins = listOf(china) + cities.filter { it.code == "CN" }
    private val names = HashMap<String, Place>()
    private val towns = HashMap<String, MutableList<Place>>()
    private val marks = Regex("\\p{M}+")
    private val parts = Regex("[a-zA-Z]+|[\\u3400-\\u9fff]+")
    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(marks, "").lowercase(Locale.ROOT)
    private fun index(text: String) = parts.findAll(normalize(text)).joinToString("") { it.value }
    private val commonCodes = setOf("hk","mo","jp","us","sg","kr","tw","de","ca","gb","uk","fr","ru","nl","cn","au")
    private val excluded = setOf("IP","ID","GB","IT","IN","AT","BY","TO","AS","NO","IS","ME","MY","DO","BE")
    private val metric = Regex("(?:剩余|流量|到期|过期|重置|官网|套餐|公告|expire|traffic|quota)", RegexOption.IGNORE_CASE)

    init {
        for (place in country.values) {
            for (name in listOf(place.english, place.chinese, Locale("", place.code).getDisplayCountry(Locale.ENGLISH),
                Locale("", place.code).getDisplayCountry(Locale.TRADITIONAL_CHINESE))) {
                val key = index(name)
                if (key.length >= 2) names[key] = place
            }
        }
        for ((k, code) in mapOf("usa" to "US","unitedstates" to "US","uk" to "GB","korea" to "KR",
            "hongkong" to "HK", "macau" to "MO","macao" to "MO","taiwan" to "TW","臺灣" to "TW",
            "新加坡" to "SG","狮城" to "SG","香港" to "HK","澳门" to "MO","中国" to "CN","日本" to "JP",
            "中国香港" to "HK", "中国澳门" to "MO", "中国台湾" to "TW", "中國香港" to "HK",
            "中國澳門" to "MO", "中國台灣" to "TW", "中國臺灣" to "TW")) {
            country[code]?.let { names[k] = it }
        }
        for (place in cities) if (place.code in country) {
            for (key in setOf(index(place.english), index(place.chinese))) {
                if (key.length >= 3 || (key.length >= 2 && key.first().code > 255)) {
                    towns.getOrPut(key) { ArrayList() }.add(place)
                }
            }
        }
        val aliases = mapOf("东京" to "TYO NRT HND 東京", "大阪" to "KIX OSA", "首尔" to "ICN SEL 首爾",
            "洛杉矶" to "LAX 洛杉磯", "纽约" to "NYC JFK 紐約", "西雅图" to "SEA 西雅圖",
            "圣何塞" to "SJC 聖荷西", "法兰克福" to "FRA 法蘭克福", "伦敦" to "LHR 倫敦",
            "旧金山" to "SFO 三藩市 舊金山", "阿姆斯特丹" to "AMS", "台北" to "TPE 臺北",
            "新加坡" to "SIN", "香港" to "HKG", "巴黎" to "CDG", "悉尼" to "SYD 雪梨")
        for ((name, alternatives) in aliases) {
            val city = towns[name]?.firstOrNull() ?: continue
            for (token in alternatives.split(' ')) towns[normalize(token)] = arrayListOf(city)
        }
    }

    fun fullName(place: Place): String {
        val parent = country[place.code]?.name ?: return place.name
        return if (parent == place.name) parent else "$parent · ${place.name}"
    }

    private fun flag(s: String): Place? {
        var i = 0
        while (i < s.length) {
            val a = s.codePointAt(i)
            i += Character.charCount(a)
            if (a !in 0x1F1E6..0x1F1FF || i == s.length) continue
            val b = s.codePointAt(i)
            if (b !in 0x1F1E6..0x1F1FF) continue
            val code = ('A' + (a - 0x1F1E6)).toString() + ('A' + (b - 0x1F1E6))
            country[code]?.let { return it }
        }
        return null
    }

    fun resolve(raw: String): Place? {
        val text = raw.take(200)
        if (text.isBlank() || metric.containsMatchIn(text)) return null
        val words = parts.findAll(Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks,"")).toList()
        val keys = linkedSetOf<String>()
        var iso: Place? = null
        for ((i, match) in words.withIndex()) {
            val value = match.value
            val key = value.lowercase(Locale.ROOT)
            if (key.first().code > 255) {
                for (start in key.indices) for (len in minOf(12,key.length - start) downTo 2) {
                    keys.add(key.substring(start, start + len))
                }
            } else {
                val code = value.uppercase(Locale.ROOT)
                val unit = match.range.first > 0 && text.take(match.range.first).trimEnd().lastOrNull()?.isDigit() == true
                if (iso == null && code.length == 2 && (key in commonCodes || value == code) &&
                    !(code == "GB" && unit) && (code !in excluded || i == 0)) iso = country[code]
                for (end in minOf(i + 4, words.size) downTo i + 1) {
                    keys.add(words.subList(i,end).joinToString("") { it.value.lowercase(Locale.ROOT) })
                }
            }
        }
        val named = keys.firstNotNullOfOrNull { names[it] }
        val flagged = flag(text)
        val region = if (flagged?.code == "CN" && named?.code in setOf("HK","MO","TW")) named
            else flagged ?: named ?: iso
        val city = keys.firstNotNullOfOrNull { key ->
            towns[key]?.firstOrNull { region == null || it.code == region.code }
        }
        if (city != null && (region == null || city.chinese != region.chinese)) return city
        return region ?: city
    }

    fun collect(nodes: Sequence<Pair<Long,String>>, activeId: Long): NodeMap {
        val points = linkedMapOf<String,Place>()
        var active: Place? = null
        for ((id, title) in nodes) {
            val place = resolve(title) ?: continue
            val merged = points.getOrPut(place.code + "/" + place.chinese) { place }
            if (id == activeId) active = merged
        }
        return NodeMap(points.values.toList(), active)
    }
}
