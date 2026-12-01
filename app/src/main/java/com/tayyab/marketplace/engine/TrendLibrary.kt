package com.tayyab.marketplace.engine

import com.tayyab.marketplace.data.Ad
import com.tayyab.marketplace.data.ItemPrice
import com.tayyab.marketplace.data.ItemRow
import com.tayyab.marketplace.data.Signal
import com.tayyab.marketplace.data.SignalSource
import com.tayyab.marketplace.data.StoreRole
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale

/** One product as seen across every store — the unit of the Trend Library. */
data class TrendGroup(
    val key: String,
    val title: String,
    val brand: String,
    val category: String,
    val image: String,
    val sku: String,
    val model: String,
    /** Every store selling it; in-stock cheapest first. */
    val offers: List<ItemRow>,
    val demand: Int,
    val why: List<String>,
    val adCount: Int,
    val maxAdDays: Int
) {
    private val live get() = offers.filter { it.available && it.price != null }
    val low: ItemRow? get() = live.minByOrNull { it.price!! }
    val high: ItemRow? get() = live.maxByOrNull { it.price!! }
    val suppliers get() = offers.filter { it.role != StoreRole.COMPETITOR }
    val competitors get() = offers.filter { it.role != StoreRole.SUPPLIER }
    val inStock get() = live.size
    val stores get() = offers.map { it.storeId }.distinct().size
    val maxDiscount get() = offers.maxOfOrNull { it.discountPct } ?: 0
    /** Cheapest offer moved since last sync: negative = cheaper (basis points). */
    val changeBp: Long get() {
        val l = low ?: return 0
        val prev = l.prevPrice ?: return 0
        return if (prev <= 0) 0 else (l.price!! - prev) * 10_000 / prev
    }
    val lastChange get() = offers.mapNotNull { it.lastChangedAt }.maxOrNull()
    /** Google-friendly search phrase: brand + product words, without model codes. */
    val keyword: String get() = TrendLibrary.keywordOf(title, brand)
}

data class PricePoint(val at: Long, val price: Long)

data class PriceTrend(
    val points: List<PricePoint>,
    val high: PricePoint?,
    val low: PricePoint?,
    val now: Long?,
    val change30Bp: Long?
)

data class SeoReport(
    val keyword: String,
    val suggestions: List<String>,
    /** typed text → position (1-based) where the keyword appears in Google suggestions, 0 = not shown. */
    val visibility: List<Pair<String, Int>>,
    val related: List<String>,
    val titleIdea: String,
    val searchLinks: List<Pair<String, String>>
)

object TrendLibrary {

    fun build(rows: List<ItemRow>, signals: List<Signal>, ads: List<Ad>): List<TrendGroup> {
        val groups = LinkedHashMap<String, MutableList<ItemRow>>()
        rows.forEach { r ->
            val code = ModelCodes.strong(r.modelKey.split(' ').filter { it.isNotBlank() }).firstOrNull()
            groups.getOrPut(code ?: "id${r.id}") { ArrayList() } += r
        }
        return groups.map { (k, list) -> group(k, list, signals, ads) }
            .sortedWith(compareByDescending<TrendGroup> { it.demand }.thenByDescending { it.stores }.thenByDescending { it.maxDiscount })
    }

    fun group(key: String, list: List<ItemRow>, signals: List<Signal>, ads: List<Ad>): TrendGroup {
        val offers = list.sortedWith(compareBy<ItemRow> { if (it.available && it.price != null) 0 else 1 }.thenBy { it.price ?: Long.MAX_VALUE })
        val main = offers.first()
        val why = mutableListOf<String>()
        var demand = 0
        signals.filter { matchesKeyword(main.title, it.keyword) }.sortedByDescending { it.score }.take(3).forEach { s ->
            demand = if (demand == 0) s.score else minOf(95, demand + s.score / 10)
            why += SignalSource.label(s.source) + ": " + s.keyword
        }
        val codes = if (key.startsWith("id")) emptyList() else listOf(key)
        val myAds = ads.filter { a -> codes.any { a.modelKey.contains(it) } || list.any { it.id == a.matchedItemId } }
        val maxDays = myAds.maxOfOrNull { it.daysRunning } ?: 0
        if (myAds.isNotEmpty()) { demand = minOf(100, demand + 15 + minOf(20, maxDays)); why += "${myAds.size} FB ads (${maxDays} din)" }
        val stores = list.map { it.storeId }.distinct().size
        if (stores >= 2) { if (demand > 0) demand = minOf(95, demand + minOf(10, 3 * (stores - 1))); why += "$stores stores bech rahe" }
        return TrendGroup(
            key = key, title = main.title, brand = list.firstOrNull { it.brand.isNotBlank() }?.brand.orEmpty(),
            category = list.firstOrNull { it.category.isNotBlank() }?.category.orEmpty(),
            image = list.firstOrNull { it.imageUrl.isNotBlank() }?.imageUrl.orEmpty(),
            sku = list.firstOrNull { it.sku.isNotBlank() }?.sku.orEmpty(),
            model = if (key.startsWith("id")) ModelCodes.extract(main.title).firstOrNull().orEmpty() else key,
            offers = offers, demand = demand, why = why, adCount = myAds.size, maxAdDays = maxDays
        )
    }

    /** Daily lowest price across all stores + all-time high/low with their dates. */
    fun trend(prices: List<ItemPrice>): PriceTrend {
        if (prices.isEmpty()) return PriceTrend(emptyList(), null, null, null, null)
        val cal = Calendar.getInstance()
        val byDay = prices.groupBy { p -> cal.timeInMillis = p.at; cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0); cal.timeInMillis }
        val pts = byDay.map { (day, list) -> PricePoint(day, list.minOf { it.price }) }.sortedBy { it.at }
        val now = pts.last().price
        val monthAgo = System.currentTimeMillis() - 30L * 86_400_000
        val base = pts.lastOrNull { it.at <= monthAgo } ?: pts.first()
        val ch = if (base.price > 0 && pts.size > 1) (now - base.price) * 10_000 / base.price else null
        return PriceTrend(pts, pts.maxByOrNull { it.price }, pts.minByOrNull { it.price }, now, ch)
    }

    private val stopWords = setOf("with", "and", "the", "for", "new", "original", "best", "price", "in", "pakistan", "official", "warranty", "inch", "ltr", "liter")

    fun keywordOf(title: String, brand: String): String {
        val codes = ModelCodes.extract(title).toSet()
        val words = title.replace(Regex("[()\\[\\],|/+\"-]"), " ").split(Regex("\\s+"))
            .filter { w ->
                val u = w.uppercase(Locale.ROOT).replace(".", "")
                w.length > 1 && u !in codes && w.any { it.isLetter() } && w.lowercase(Locale.ROOT) !in stopWords &&
                    !(codes.any { it.contains(u) } && (u.length <= 4 || u.any { it.isDigit() }))
            }
            .map { it.lowercase(Locale.ROOT) }
        val b = brand.lowercase(Locale.ROOT)
        val product = words.filter { it != b }.take(2)
        return (listOfNotNull(b.ifBlank { null }) + product).joinToString(" ").ifBlank { title.lowercase(Locale.ROOT).take(30) }
    }

    /** Blocking (network). Where does this keyword show up while people type in Google? */
    fun seo(keyword: String, brand: String): SeoReport {
        val kw = keyword.trim().lowercase(Locale.ROOT)
        val prefixes = buildList {
            val firstWord = kw.substringBefore(' ')
            if (firstWord.length >= 3) add(firstWord.take(3))
            add(firstWord)
            if (kw.contains(' ')) { val second = kw.substringAfter(' '); add(firstWord + " " + second.take(2)); add(kw) }
        }.distinct()
        val visibility = prefixes.map { p ->
            val sug = GoogleSuggest.fetch(p)
            val pos = sug.indexOfFirst { it.lowercase(Locale.ROOT).contains(kw) || matchesKeyword(it, kw) }
            p to (pos + 1)
        }
        val main = GoogleSuggest.fetch(kw)
        val related = (GoogleSuggest.fetch("$kw price") + GoogleSuggest.fetch("best $kw") + main).map { it.trim() }.distinct().filter { it != kw }.take(15)
        val top = related.firstOrNull { it.contains("price", true) || it.contains("pakistan", true) }
        val title = listOf(brand.takeIf { it.isNotBlank() && !kw.contains(it.lowercase(Locale.ROOT)) }, kw.split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } },
            "– Best Price in Pakistan | COD").filterNotNull().joinToString(" ")
        val q = URLEncoder.encode(kw, "UTF-8")
        val links = listOf(
            "Google" to "https://www.google.com/search?q=$q+price+in+pakistan",
            "Google Shopping" to "https://www.google.com/search?tbm=shop&q=$q",
            "Daraz" to "https://www.daraz.pk/catalog/?q=$q",
            "OLX" to "https://www.olx.com.pk/items/q-" + kw.replace(' ', '-'),
            "FB Marketplace" to "https://www.facebook.com/marketplace/search/?query=$q",
            "Etsy" to "https://www.etsy.com/search?q=$q",
            "Amazon" to "https://www.amazon.com/s?k=$q"
        )
        return SeoReport(kw, main, visibility, related, if (top != null) title else title, links)
    }

    fun googleTrendsUrl(keyword: String, geo: String, range: String): String =
        "https://trends.google.com/trends/explore?q=" + URLEncoder.encode(keyword, "UTF-8") + (if (geo.isNotBlank()) "&geo=$geo" else "") + "&date=" + URLEncoder.encode(range, "UTF-8")
}
