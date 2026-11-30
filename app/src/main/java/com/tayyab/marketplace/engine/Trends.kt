package com.tayyab.marketplace.engine

import com.tayyab.marketplace.core.net.FetchResult
import com.tayyab.marketplace.core.net.HttpClient
import org.json.JSONArray
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

data class TrendTopic(val title: String, val traffic: String, val trafficNum: Int, val news: List<String>, val picture: String)

/** Google Trends "Trending now" public RSS feed for Pakistan. */
object GoogleTrends {
    const val FEED = "https://trends.google.com/trending/rss?geo=PK"

    fun fetch(): Result<List<TrendTopic>> = when (val r = HttpClient.fetchHtml(FEED)) {
        is FetchResult.Success -> runCatching { parse(r.html) }
        is FetchResult.Failure -> Result.failure(IllegalStateException(r.message))
    }

    fun parse(xml: String): List<TrendTopic> {
        val items = Regex("<item>(.*?)</item>", RegexOption.DOT_MATCHES_ALL).findAll(xml)
        return items.map { m ->
            val body = m.groupValues[1]
            fun tag(t: String) = Regex("<$t>(.*?)</$t>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1)?.let(::clean).orEmpty()
            val traffic = tag("ht:approx_traffic")
            val news = Regex("<ht:news_item_title>(.*?)</ht:news_item_title>", RegexOption.DOT_MATCHES_ALL).findAll(body).map { clean(it.groupValues[1]) }.toList()
            TrendTopic(tag("title"), traffic, trafficToInt(traffic), news, tag("ht:picture"))
        }.filter { it.title.isNotBlank() }.toList()
    }

    fun trafficToInt(t: String): Int {
        val n = t.filter { it.isDigit() }.toIntOrNull() ?: return 0
        return when {
            t.contains("M", true) -> n * 1_000_000
            t.contains("K", true) -> n * 1_000
            else -> n
        }
    }

    private fun clean(s: String) = s.replace("<![CDATA[", "").replace("]]>", "").replace("&amp;", "&").replace("&#39;", "'").replace("&quot;", "\"").trim()
}

/** Google autocomplete: what people in Pakistan type after a product word (buyer intent). */
object GoogleSuggest {
    fun fetch(q: String): List<String> {
        val url = "https://suggestqueries.google.com/complete/search?client=firefox&hl=en&gl=pk&q=" + URLEncoder.encode(q, "UTF-8")
        val r = HttpClient.fetchJson(url)
        return if (r is FetchResult.Success) runCatching { parse(r.html) }.getOrElse { emptyList() } else emptyList()
    }

    fun parse(json: String): List<String> {
        val arr = JSONArray(json).optJSONArray(1) ?: return emptyList()
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    private val intent = listOf("price", "pakistan", "best", "buy", "online", "sale", "daraz", "rate", "cheap", "review", "olx", "installment")

    /** 0..100 — how many suggestions show buying intent. */
    fun intentScore(keyword: String, suggestions: List<String>): Int {
        if (suggestions.isEmpty()) return 0
        val buying = suggestions.count { s -> intent.any { s.contains(it, true) } }
        return (35 + buying * 7 + suggestions.size * 2).coerceAtMost(100)
    }
}

/** Pakistani buying seasons (static knowledge, month 1..12). */
object Season {
    data class Pick(val keyword: String, val why: String, val score: Int)

    fun picks(month: Int = Calendar.getInstance().get(Calendar.MONTH) + 1): List<Pick> {
        val out = mutableListOf<Pick>()
        if (month in listOf(10, 11, 12, 1, 2)) out += listOf(
            Pick("room heater", "Sardi — heaters ki demand", 92), Pick("gas heater", "Sardi", 88), Pick("electric geyser", "Sardi — garam pani", 90),
            Pick("instant geyser", "Sardi", 86), Pick("electric blanket", "Sardi", 78), Pick("kettle", "Chai season", 70), Pick("hair dryer", "Sardi / shaadi", 66)
        )
        if (month in listOf(11, 12, 1, 2, 3)) out += listOf(
            Pick("microwave oven", "Shaadi season — jahez / gifts", 74), Pick("air fryer", "Gift + healthy cooking", 80),
            Pick("food factory", "Jahez", 68), Pick("LED TV", "Shaadi season", 72), Pick("refrigerator", "Jahez", 70)
        )
        if (month in listOf(3, 4, 5, 6, 7, 8)) out += listOf(
            Pick("inverter AC", "Garmi", 95), Pick("room cooler", "Garmi", 90), Pick("pedestal fan", "Garmi", 85),
            Pick("water dispenser", "Garmi", 80), Pick("deep freezer", "Garmi", 78), Pick("UPS", "Load shedding", 82), Pick("solar fan", "Load shedding", 76)
        )
        if (month in listOf(2, 3, 4)) out += listOf(Pick("chopper", "Ramzan prep", 72), Pick("juicer blender", "Ramzan / garmi", 75))
        if (month in listOf(6, 7)) out += listOf(Pick("deep freezer", "Eid ul Adha — gosht", 90), Pick("meat mincer", "Eid ul Adha", 84))
        return out.distinctBy { it.keyword }
    }
}

/** Words that mark a Google-Trends topic as a product (not news / cricket / celebrities). */
object ProductWords {
    val list = listOf(
        "heater", "geyser", "ac", "inverter", "cooler", "fan", "fridge", "refrigerator", "freezer", "tv", "led", "oled", "qled",
        "microwave", "oven", "air fryer", "fryer", "blender", "juicer", "chopper", "kettle", "iron", "vacuum", "washing machine",
        "dispenser", "ups", "solar", "battery", "phone", "iphone", "samsung", "infinix", "tecno", "redmi", "xiaomi", "oppo", "vivo",
        "laptop", "watch", "earbuds", "airpods", "speaker", "trimmer", "shaver", "hair dryer", "straightener", "stove", "hob", "cooker",
        "sandwich", "toaster", "grill", "mixer", "dawlance", "haier", "pel", "orient", "gree", "kenwood", "westpoint", "anex", "philips"
    )

    fun isProduct(text: String): Boolean {
        val t = " " + text.lowercase(Locale.ROOT) + " "
        return list.any { w -> t.contains(" $w ") || t.contains(" $w") && w.length > 4 }
    }
}

/** Does [title] match [keyword]? (all keyword words appear in the title). */
fun matchesKeyword(title: String, keyword: String): Boolean {
    val t = title.lowercase(Locale.ROOT)
    val words = keyword.lowercase(Locale.ROOT).split(Regex("[^a-z0-9]+")).filter { it.length > 1 }
    if (words.isEmpty()) return false
    return words.all { w -> t.contains(w) || (w.endsWith("s") && t.contains(w.dropLast(1))) }
}
