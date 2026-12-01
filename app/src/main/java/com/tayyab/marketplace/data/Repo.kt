package com.tayyab.marketplace.data

import androidx.room.withTransaction
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.core.net.FetchResult
import com.tayyab.marketplace.core.net.HttpClient
import com.tayyab.marketplace.core.net.ProductExtractor
import com.tayyab.marketplace.core.net.ShopifyAdapter
import com.tayyab.marketplace.engine.CatalogReader
import com.tayyab.marketplace.engine.CatalogResult
import com.tayyab.marketplace.engine.CopyWriter
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.GoogleSuggest
import com.tayyab.marketplace.engine.GoogleTrends
import com.tayyab.marketplace.engine.ModelCodes
import com.tayyab.marketplace.engine.Opportunity
import com.tayyab.marketplace.engine.OpportunityEngine
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.engine.ProductWords
import com.tayyab.marketplace.engine.Season
import com.tayyab.marketplace.engine.matchesKeyword
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

data class SyncReport(val store: Store, val ok: Boolean, val message: String, val total: Int = 0, val added: Int = 0, val drops: Int = 0, val rises: Int = 0) {
    fun summary() = if (!ok) message else listOfNotNull(
        "$total products", drops.takeIf { it > 0 }?.let { "$it price kam" }, rises.takeIf { it > 0 }?.let { "$it price zyada" }, added.takeIf { it > 0 }?.let { "$it naye" }
    ).joinToString(" • ")
}

data class TrendReport(val googleTrends: Int, val searches: Int, val season: Int, val error: String?)

data class CapturedAd(val libraryId: String, val text: String, val imageUrl: String, val started: String, val page: String = "")

data class GoalStats(
    val target: Long,
    val earned: Long,          // delivered this month
    val pipeline: Long,        // expected from open orders
    val avgProfit: Long,       // per sale (history or live listings)
    val salesNeeded: Int,      // remaining sales this month
    val perDay: Double,
    val deliveredThisMonth: Int,
    val daysLeft: Int
) {
    val progress: Float get() = if (target <= 0) 0f else (earned.toFloat() / target).coerceIn(0f, 1f)
}

class Repo(val db: AppDb, val settings: SettingsStore, private val notify: (List<Event>) -> Unit) {

    /** Browser-engine fallback (set by the app) for phones where the HTTP client cannot connect. */
    @Volatile var webFallback: (suspend (String) -> String?)? = null

    /** Normal HTTP first; on a connection problem, try the same URL through the browser engine. */
    fun robustJson(url: String): FetchResult {
        val r = HttpClient.fetchJson(url)
        if (r is FetchResult.Failure && r.kind in setOf(com.tayyab.marketplace.core.net.FailureKind.OFFLINE, com.tayyab.marketplace.core.net.FailureKind.TIMEOUT, com.tayyab.marketplace.core.net.FailureKind.OTHER)) {
            val fb = webFallback ?: return r
            val txt = runCatching { kotlinx.coroutines.runBlocking { fb(url) } }.getOrNull()?.trim()
            if (txt != null && (txt.startsWith("{") || txt.startsWith("["))) return FetchResult.Success(txt, url)
            return r.copy(message = r.message + " (browser se bhi nahi khula — internet / app ki data permission check karein)")
        }
        return r
    }

    // ---------------- flows ----------------
    fun stores() = db.stores().observe()
    fun store(id: Long) = db.stores().observe(id)
    fun items(storeId: Long, q: String, limit: Int = 400): Flow<List<ItemRow>> =
        db.items().search(storeId, q.trim(), q.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9]"), ""), limit)
    fun item(id: Long) = db.items().observe(id)
    suspend fun itemRow(id: Long) = db.items().row(id)
    fun itemHistory(id: Long) = db.prices().observe(id)
    fun itemCount() = db.items().countFlow()
    fun signals() = db.signals().observe()
    fun ads() = db.ads().observe()
    fun adCount() = db.ads().countFlow()
    fun listings() = db.listings().observe()
    fun listing(id: Long) = db.listings().observe(id)
    suspend fun getListing(id: Long) = db.listings().get(id)
    fun orders() = db.orders().observe()
    fun events(limit: Int = 100) = db.events().observe(limit)
    fun unread() = db.events().unread()
    suspend fun markRead() = db.events().markRead()

    // ---------------- supplier database ----------------

    suspend fun ensureDefaults() {
        if (db.stores().count() > 0) return
        listOf(
            Store(name = "Japan Electronics", homeUrl = "https://japanelectronics.com.pk", platform = Platform.SHOPIFY, city = "Rawalpindi / Islamabad", adQuery = "Japan Electronics", color = 0xFFEF4444),
            Store(name = "Bismillah Electronics", homeUrl = "https://bismillahelectronics.pk", platform = Platform.SHOPIFY, adQuery = "Bismillah Electronics", color = 0xFF10B981),
            Store(name = "Umar Electronics", homeUrl = "https://umarelectronics.pk", platform = Platform.AUTO, city = "Islamabad", adQuery = "Umar Electronics", color = 0xFF3B82F6),
            Store(name = "Powerhouse Express", homeUrl = "https://powerhouseexpress.com.pk", platform = Platform.AUTO, adQuery = "Powerhouse Express", color = 0xFFF59E0B, enabled = false),
            Store(name = "Applimart", homeUrl = "https://applimart.pk", platform = Platform.AUTO, color = 0xFF8B5CF6, enabled = false),
            Store(name = "GoShop", homeUrl = "https://goshop.pk", platform = Platform.AUTO, color = 0xFF06B6D4, enabled = false),
            Store(name = "Shopon", homeUrl = "https://shopon.pk", platform = Platform.AUTO, color = 0xFFEC4899, enabled = false)
        ).forEach { db.stores().insert(it) }
    }

    suspend fun getStore(id: Long) = db.stores().get(id)
    suspend fun saveStore(s: Store): Long = if (s.id == 0L) db.stores().insert(s) else { db.stores().update(s); s.id }
    suspend fun deleteStore(s: Store) = db.withTransaction { db.items().deleteForStore(s.id); db.stores().delete(s) }

    suspend fun syncAll(progress: (String) -> Unit = {}): List<SyncReport> =
        db.stores().all().filter { it.enabled && it.platform != Platform.MANUAL }.map { st -> progress(st.name); sync(st) { p, n -> progress("${st.name}: page $p • $n products") } }

    suspend fun sync(store: Store, progress: (Int, Int) -> Unit = { _, _ -> }): SyncReport = withContext(Dispatchers.IO) {
        val res = CatalogReader.read(store.homeUrl, store.platform, progress = progress, fetch = { robustJson(it) })
        if (res is CatalogResult.Error) {
            db.stores().update(store.copy(lastError = res.message.take(300)))
            return@withContext SyncReport(store, false, res.message)
        }
        res as CatalogResult.Ok
        val now = System.currentTimeMillis()
        val first = store.lastSyncAt == null
        val existing = db.items().forStore(store.id).associateBy { it.key }
        val inserts = ArrayList<Item>(); val updates = ArrayList<Item>(); val prices = ArrayList<ItemPrice>()
        val changed = ArrayList<Pair<Item, Long?>>() // item, old price
        var added = 0; var drops = 0; var rises = 0
        val seen = HashSet<String>()
        for (ci in res.items) {
            seen += ci.key
            val old = existing[ci.key]
            val mk = ModelCodes.key(ci.title)
            if (old == null) {
                inserts += Item(storeId = store.id, key = ci.key, title = ci.title, brand = ci.brand, category = ci.category, modelKey = mk, url = ci.url,
                    imageUrl = ci.imageUrl, price = ci.price, oldPrice = ci.oldPrice, available = ci.available, firstSeen = now, lastSeen = now, sku = ci.sku)
                if (!first) added++
                continue
            }
            var prev = old.prevPrice; var changedAt = old.lastChangedAt
            val p = ci.price
            if (p != null && old.price != null && p != old.price) {
                val bp = (p - old.price) * 10_000 / old.price
                if (abs(bp) >= 50) { if (bp < 0) drops++ else rises++ }
                prev = old.price; changedAt = now
                prices += ItemPrice(itemId = old.id, price = p, at = now)
            }
            if (old.available != ci.available) changedAt = now
            val upd = old.copy(title = ci.title, brand = ci.brand.ifBlank { old.brand }, category = ci.category.ifBlank { old.category }, modelKey = mk,
                url = ci.url.ifBlank { old.url }, imageUrl = ci.imageUrl.ifBlank { old.imageUrl }, price = p ?: old.price, oldPrice = ci.oldPrice,
                prevPrice = prev, available = ci.available, lastSeen = now, lastChangedAt = changedAt, gone = false, sku = ci.sku.ifBlank { old.sku })
            updates += upd
            if (changedAt == now) changed += upd to old.price
        }
        if (!res.partial) existing.values.filter { it.key !in seen && !it.gone }.forEach { updates += it.copy(gone = true, lastChangedAt = now) }
        db.withTransaction {
            if (inserts.isNotEmpty()) {
                val ids = db.items().insertAll(inserts)
                db.prices().insertAll(inserts.mapIndexedNotNull { i, it -> it.price?.let { pr -> ItemPrice(itemId = ids[i], price = pr, at = now) } })
            }
            updates.chunked(400).forEach { db.items().updateAll(it) }
            if (prices.isNotEmpty()) db.prices().insertAll(prices)
            db.stores().update(store.copy(
                platform = if (store.platform == Platform.AUTO) res.platform else store.platform, lastSyncAt = now,
                lastError = if (res.partial) "Catalogue ka kuch hissa mila." else "", productCount = res.items.size
            ))
        }
        val events = ArrayList<Event>()
        if (changed.isNotEmpty()) events += checkMyListings(store, changed)
        if (!first && (drops + added) > 0) events += Event(kind = EventKind.PRICE_DROP, title = "${store.name}: $drops price kam, $added naye products", storeId = store.id)
        if (events.isNotEmpty()) { db.events().insertAll(events); notify(events.filter { it.listingId != null }) }
        SyncReport(store, true, if (first) "${res.items.size} products database mein aa gaye" else "Sync mukammal", res.items.size, added, drops, rises)
    }

    /** Supplier cost or competitor price changed for something in MY store → alert + update the listing. */
    private suspend fun checkMyListings(store: Store, changed: List<Pair<Item, Long?>>): List<Event> {
        val out = ArrayList<Event>()
        val listings = db.listings().all().filter { it.status != ListingStatus.SOLD_OUT }
        if (listings.isEmpty()) return out
        val s = settings.current
        for ((item, oldPrice) in changed) {
            // 1) my supplier item
            listings.filter { it.supplierItemId == item.id }.forEach { l ->
                var upd = l.copy(cost = item.price ?: l.cost, updatedAt = System.currentTimeMillis())
                if (!item.available) {
                    out += Event(kind = EventKind.OUT, title = "Supplier ke paas stock khatam: ${l.title}", detail = "${store.name} — naye orders na lein ya doosra supplier", listingId = l.id, itemId = item.id)
                    if (l.status == ListingStatus.LIVE) upd = upd.copy(status = ListingStatus.PAUSED)
                } else if (item.price != null && oldPrice != null && item.price != oldPrice) {
                    val profit = if (upd.price != null) Pricing.profitAt(upd.price!!, CostModel.of(item.price, s)) else null
                    val kind = if (item.price > oldPrice && (profit == null || profit < s.minProfit)) EventKind.MARGIN_RISK else if (item.price < oldPrice) EventKind.PRICE_DROP else EventKind.PRICE_RISE
                    out += Event(kind = kind, title = "${l.title}: supplier price ${Money.format(oldPrice)} → ${Money.format(item.price)}",
                        detail = profit?.let { "Aap ka profit ab ${Money.format(it)}" + if (it < s.minProfit) " — price update karein" else "" }.orEmpty(),
                        listingId = l.id, itemId = item.id, oldPrice = oldPrice, newPrice = item.price)
                }
                db.listings().update(upd)
            }
            // 2) competitor selling the same model cheaper than me
            if (store.isCompetitor && item.available && item.price != null) {
                val codes = ModelCodes.strong(item.modelKey.split(' ').filter { it.isNotBlank() })
                if (codes.isEmpty()) continue
                listings.filter { l -> l.supplierItemId != item.id && codes.any { c -> ModelCodes.key(l.title + " " + l.model).contains(c) } }.forEach { l ->
                    if (l.marketLow == null || item.price < l.marketLow) db.listings().update(l.copy(marketLow = item.price, marketStore = store.name))
                    if (l.price != null && item.price < l.price) {
                        out += Event(kind = EventKind.UNDERCUT, title = "${store.name} ab ${Money.format(item.price)} par: ${l.title}",
                            detail = "Aap ki price ${Money.format(l.price)} — Price Lab mein nayi price dekhein", listingId = l.id, itemId = item.id, oldPrice = oldPrice, newPrice = item.price)
                    }
                }
            }
        }
        return out
    }

    // ---------------- trends ----------------

    suspend fun refreshTrends(): TrendReport = withContext(Dispatchers.IO) {
        val s = settings.current
        var err: String? = null
        // Google Trends (Pakistan, trending now)
        val gt = GoogleTrends.fetch()
        var gtCount = 0
        gt.onSuccess { topics ->
            val sig = topics.map { t ->
                val product = ProductWords.isProduct(t.title + " " + t.news.joinToString(" "))
                Signal(source = SignalSource.GOOGLE_TRENDS, keyword = t.title, score = (if (product) 70 else 30) + minOf(25, t.trafficNum / 4000),
                    detail = (if (product) "Product trend • " else "General trend • ") + t.traffic + " searches" + (t.news.firstOrNull()?.let { " • $it" } ?: ""),
                    url = "https://trends.google.com/trends/explore?geo=PK&q=" + java.net.URLEncoder.encode(t.title, "UTF-8"))
            }
            db.signals().clearSource(SignalSource.GOOGLE_TRENDS); db.signals().insertAll(sig); gtCount = sig.size
        }.onFailure { err = "Google Trends: ${it.message}" }
        // Season
        val season = Season.picks()
        db.signals().clearSource(SignalSource.SEASON)
        db.signals().insertAll(season.map { Signal(source = SignalSource.SEASON, keyword = it.keyword, score = it.score, detail = it.why) })
        // Google search intent for my keywords + season keywords
        val keys = (s.seedList + season.map { it.keyword }).distinctBy { it.lowercase(Locale.ROOT) }.take(20)
        val search = keys.mapNotNull { k ->
            val sug = GoogleSuggest.fetch(k)
            if (sug.isEmpty()) null else Signal(source = SignalSource.GOOGLE_SEARCH, keyword = k, score = GoogleSuggest.intentScore(k, sug),
                detail = sug.take(5).joinToString(" • "), url = "https://www.google.com/search?q=" + java.net.URLEncoder.encode("$k price in pakistan", "UTF-8"))
        }
        if (search.isNotEmpty()) { db.signals().clearSource(SignalSource.GOOGLE_SEARCH); db.signals().insertAll(search) }
        else if (err == null) err = "Google search signals nahi mile (internet check karein)"
        // FB ads → keywords
        val ads = db.ads().all()
        val adSig = ads.groupBy { it.query.ifBlank { it.page } }.filter { it.key.isNotBlank() }.map { (q, list) ->
            val days = list.maxOf { it.daysRunning }
            Signal(source = SignalSource.FB_ADS, keyword = q, score = (50 + list.size * 3 + minOf(30, days)).coerceAtMost(100), detail = "${list.size} active ads • sab se purana $days din")
        }
        db.signals().clearSource(SignalSource.FB_ADS); if (adSig.isNotEmpty()) db.signals().insertAll(adSig)
        TrendReport(gtCount, search.size, season.size, err)
    }

    suspend fun addKeyword(k: String) {
        if (k.isBlank()) return
        val sug = withContext(Dispatchers.IO) { GoogleSuggest.fetch(k) }
        db.signals().insertAll(listOf(Signal(source = SignalSource.MY_KEYWORD, keyword = k.trim(), score = maxOf(50, GoogleSuggest.intentScore(k, sug)), detail = sug.take(5).joinToString(" • "))))
    }

    suspend fun deleteSignal(id: Long) = db.signals().delete(id)

    // ---------------- opportunities ----------------

    suspend fun opportunities(keyword: String = "", limit: Int = 80): List<Opportunity> = withContext(Dispatchers.Default) {
        val s = settings.current
        val all = db.items().searchOnce("", 30_000)
        val byCode = HashMap<String, MutableList<ItemRow>>()
        all.forEach { r -> ModelCodes.strong(r.modelKey.split(' ').filter { it.isNotBlank() }).forEach { c -> byCode.getOrPut(c) { ArrayList() } += r } }
        val signals = db.signals().all()
        val ads = db.ads().all()
        val listed = db.listings().all().mapNotNull { it.supplierItemId }.toSet()
        val candidates = all.asSequence()
            .filter { it.role != StoreRole.COMPETITOR && it.available && it.price != null && it.price in s.minItemPrice..s.maxItemPrice }
            .filter { keyword.isBlank() || matchesKeyword(it.title, keyword) || it.title.contains(keyword, true) }
            .filter { it.id !in listed }
            .toList()
        val ranked = candidates.mapNotNull { r ->
            val codes = ModelCodes.strong(r.modelKey.split(' ').filter { it.isNotBlank() })
            val same = codes.flatMap { byCode[it].orEmpty() }.distinctBy { it.id }
            OpportunityEngine.evaluate(r, same, signals, ads, s)
        }
        // one best supplier offer per model
        ranked.sortedByDescending { it.score }
            .distinctBy { o -> ModelCodes.strong(o.item.modelKey.split(' ').filter { it.isNotBlank() }).firstOrNull() ?: "id${o.item.id}" }
            .take(limit)
    }

    suspend fun opportunityFor(itemId: Long): Opportunity? = withContext(Dispatchers.Default) {
        val r = db.items().row(itemId) ?: return@withContext null
        val codes = ModelCodes.strong(r.modelKey.split(' ').filter { it.isNotBlank() })
        val same = codes.take(3).flatMap { db.items().byModel(it) }.distinctBy { it.id }
        OpportunityEngine.evaluate(r, same, db.signals().all(), db.ads().all(), settings.current)
    }

    // ---------------- mini store ----------------

    /** Turns a hunted product into a store listing: fetches all photos + details from the supplier page. */
    suspend fun createListing(o: Opportunity): Long = withContext(Dispatchers.IO) {
        val s = settings.current
        val it = o.item
        val extra = fetchDetails(it.url)
        val images = (listOf(it.imageUrl) + extra.first).filter { u -> u.isNotBlank() }.distinct().take(8)
        val code = "M360-" + settings.nextSeq("listing_seq").toString().padStart(4, '0')
        val marketHigh = (o.market.mapNotNull { m -> m.price } + listOfNotNull(it.oldPrice)).maxOrNull()
        var l = Listing(
            code = code, title = CopyWriter.title(it.title, it.brand), brand = it.brand, model = ModelCodes.extract(it.title).firstOrNull().orEmpty(),
            category = it.category, features = extra.second.joinToString("\n"), images = images.joinToString("\n"),
            price = o.price, oldPrice = marketHigh?.takeIf { h -> h > o.price }, cost = it.price, supplierItemId = it.id, supplierName = it.storeName,
            supplierUrl = it.url, marketLow = o.market.firstOrNull()?.price, marketStore = o.market.firstOrNull()?.storeName.orEmpty(),
            demandScore = o.demand, oppScore = o.score
        )
        l = l.copy(description = CopyWriter.description(l, s))
        db.listings().insert(l)
    }

    // ---------------- Trend Library ----------------

    suspend fun trendLibrary(q: String = ""): List<com.tayyab.marketplace.engine.TrendGroup> = withContext(Dispatchers.Default) {
        val rows = db.items().searchOnce("", 30_000)
        val all = com.tayyab.marketplace.engine.TrendLibrary.build(rows, db.signals().all(), db.ads().all())
        if (q.isBlank()) all else all.filter { g -> matchesKeyword(g.title, q) || g.title.contains(q, true) || g.model.contains(q.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9]"), "")) || g.sku.equals(q.trim(), true) }
    }

    suspend fun trendGroup(key: String): Pair<com.tayyab.marketplace.engine.TrendGroup, com.tayyab.marketplace.engine.PriceTrend>? = withContext(Dispatchers.Default) {
        var k = key
        if (key.startsWith("item")) {
            val r = key.removePrefix("item").toLongOrNull()?.let { db.items().row(it) } ?: return@withContext null
            k = ModelCodes.strong(r.modelKey.split(' ').filter { it.isNotBlank() }).firstOrNull() ?: "id${r.id}"
        }
        val rows = if (k.startsWith("id")) listOfNotNull(k.removePrefix("id").toLongOrNull()?.let { db.items().row(it) }) else db.items().byModel(k)
        if (rows.isEmpty()) return@withContext null
        val g = com.tayyab.marketplace.engine.TrendLibrary.group(k, rows, db.signals().all(), db.ads().all())
        val t = com.tayyab.marketplace.engine.TrendLibrary.trend(db.prices().forItems(rows.map { it.id }.take(900)))
        g to t
    }

    suspend fun seo(keyword: String, brand: String) = withContext(Dispatchers.IO) { com.tayyab.marketplace.engine.TrendLibrary.seo(keyword, brand) }

    /** "Ye bechna hai": my product from the cheapest in-stock supplier, price = cost + my profit + delivery + COD. */
    suspend fun selectGroup(g: com.tayyab.marketplace.engine.TrendGroup, myProfit: Long): Long = withContext(Dispatchers.IO) {
        val s = settings.current
        val src = g.offers.firstOrNull { it.available && it.price != null && it.role != StoreRole.COMPETITOR } ?: g.offers.first { it.price != null }
        val cost = src.price!!
        val price = Pricing.prettyUp(Pricing.priceForProfit(myProfit, CostModel.of(cost, s)), s.roundTo)
        val market = g.offers.filter { it.id != src.id && it.available && it.price != null }.minByOrNull { it.price!! }
        val extra = fetchDetails(src.url)
        val images = (listOf(src.imageUrl, g.image) + extra.first).filter { it.isNotBlank() }.distinct().take(8)
        val code = "M360-" + settings.nextSeq("listing_seq").toString().padStart(4, '0')
        val high = g.offers.mapNotNull { it.price }.maxOrNull()
        var l = Listing(code = code, title = CopyWriter.title(g.title, g.brand), brand = g.brand, model = g.model, category = g.category,
            features = extra.second.joinToString("\n"), images = images.joinToString("\n"), price = price, oldPrice = high?.takeIf { it > price },
            cost = cost, supplierItemId = src.id, supplierName = src.storeName, supplierUrl = src.url, marketLow = market?.price, marketStore = market?.storeName.orEmpty(),
            demandScore = g.demand, oppScore = g.demand, stage = 3, myProfit = myProfit)
        l = l.copy(description = CopyWriter.description(l, s))
        db.listings().insert(l)
    }

    suspend fun setMyPrice(id: Long, profit: Long?, price: Long?) = db.listings().setPrice(id, profit, price, System.currentTimeMillis())

    /** Mark the product live / not live on a platform. */
    suspend fun setLive(id: Long, platform: String, live: Boolean, url: String = "") {
        val l = db.listings().get(id) ?: return
        val map = Platforms.parse(l.platforms).toMutableMap()
        if (live) map[platform] = System.currentTimeMillis() to url else map.remove(platform)
        db.listings().setPlatforms(id, Platforms.format(map), System.currentTimeMillis())
        val now = System.currentTimeMillis()
        val cur = db.listings().get(id) ?: return
        when (platform) {
            Platforms.WHATSAPP -> db.listings().update(cur.copy(waPostedAt = if (live) now else null))
            Platforms.MARKETPLACE -> db.listings().update(cur.copy(fbPostedAt = if (live) now else null))
        }
        if (map.isEmpty()) db.listings().update((db.listings().get(id) ?: return).copy(status = ListingStatus.DRAFT))
    }

    /** Images + short feature lines from a supplier product page (Shopify JSON or page metadata). */
    private fun fetchDetails(url: String): Pair<List<String>, List<String>> {
        if (url.isBlank()) return emptyList<String>() to emptyList()
        return runCatching {
            if (url.contains("/products/")) {
                val r = HttpClient.fetchJson(url.substringBefore('?').trimEnd('/') + ".js")
                if (r is FetchResult.Success) {
                    val e = ShopifyAdapter.parseShopifyJson(JSONObject(r.html))
                    return e.images to features(e.description, e.specs)
                }
            }
            val r = HttpClient.fetchHtml(url)
            if (r is FetchResult.Success) { val e = ProductExtractor.parse(r.html, r.finalUrl); e.images to features(e.description, e.specs) }
            else emptyList<String>() to emptyList()
        }.getOrElse { emptyList<String>() to emptyList() }
    }

    private fun features(desc: String?, specs: List<Pair<String, String>>): List<String> {
        val fromSpecs = specs.take(6).map { "${it.first}: ${it.second}" }
        if (fromSpecs.size >= 3) return fromSpecs
        val text = (desc ?: "").replace(Regex("<(br|/p|/li|/h\\d)[^>]*>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ").replace("&amp;", "&")
        val lines = text.split('\n', '•', '●', '·').map { it.replace(Regex("\\s+"), " ").trim().trimStart('-', '*', '✓', '✔').trim() }
            .filter { it.length in 6..90 && !it.contains("http", true) && !it.contains("japan electronics", true) && !it.contains("bismillah", true) }
        return (fromSpecs + lines).distinct().take(6)
    }

    suspend fun newListing(title: String, price: Long?, cost: Long?): Long {
        val code = "M360-" + settings.nextSeq("listing_seq").toString().padStart(4, '0')
        return db.listings().insert(Listing(code = code, title = title, price = price, cost = cost))
    }

    suspend fun saveListing(l: Listing) = db.listings().update(l.copy(updatedAt = System.currentTimeMillis()))
    suspend fun deleteListing(l: Listing) = db.listings().delete(l)

    suspend fun setStage(id: Long, stage: Int) = db.listings().setStage(id, stage.coerceIn(2, 4), System.currentTimeMillis())
    suspend fun saveDetails(l: Listing) = db.listings().setDetails(l.id, l.title, l.features, l.description, l.cost, l.price, l.oldPrice, System.currentTimeMillis())
    suspend fun setImages(id: Long, images: List<String>) = db.listings().setImages(id, images.joinToString("\n"), System.currentTimeMillis())
    suspend fun setPoster(id: Long, f: String) = db.listings().setPoster(id, f, System.currentTimeMillis())
    suspend fun setVideo(id: Long, f: String) = db.listings().setVideo(id, f, System.currentTimeMillis())

    suspend fun markPosted(id: Long, whatsapp: Boolean) {
        val l = db.listings().get(id) ?: return
        val now = System.currentTimeMillis()
        saveListing(if (whatsapp) l.copy(waPostedAt = now, status = ListingStatus.LIVE, stage = 4) else l.copy(fbPostedAt = now, status = ListingStatus.LIVE, stage = 4))
    }

    /** Same product at every store (supplier + competitors), cheapest first. */
    suspend fun marketFor(l: Listing): List<ItemRow> {
        val codes = ModelCodes.strong(ModelCodes.extract(l.title + " " + l.model))
        val rows = codes.take(3).flatMap { db.items().byModel(it) }.toMutableList()
        l.supplierItemId?.let { id -> db.items().row(id)?.let { rows += it } }
        return rows.distinctBy { it.id }.filter { it.price != null }.sortedWith(compareBy<ItemRow> { if (it.available) 0 else 1 }.thenBy { it.price })
    }

    suspend fun refreshListingMarket(id: Long): Listing? {
        val l = db.listings().get(id) ?: return null
        val sup = l.supplierItemId?.let { db.items().get(it) }
        val codes = ModelCodes.strong(ModelCodes.extract(l.title + " " + l.model))
        val market = codes.take(3).flatMap { db.items().byModel(it) }.distinctBy { it.id }
            .filter { it.id != l.supplierItemId && it.available && it.price != null }.sortedBy { it.price }
        val upd = l.copy(cost = sup?.price ?: l.cost, marketLow = market.firstOrNull()?.price ?: l.marketLow, marketStore = market.firstOrNull()?.storeName ?: l.marketStore)
        saveListing(upd)
        return upd
    }

    // ---------------- ads ----------------

    suspend fun saveAds(query: String, storeId: Long?, ads: List<CapturedAd>): Int = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        var n = 0
        for (a in ads) {
            if (a.libraryId.isBlank()) continue
            val old = db.ads().find(a.libraryId)
            if (old != null) { db.ads().update(old.copy(lastSeenAt = now)); continue }
            val key = ModelCodes.key(a.text)
            val strong = ModelCodes.strong(key.split(' ').filter { it.isNotBlank() })
            val match = strong.take(3).flatMap { db.items().byModel(it) }.firstOrNull { it.role != StoreRole.COMPETITOR } ?: strong.take(3).flatMap { db.items().byModel(it) }.firstOrNull()
            val id = db.ads().insert(Ad(storeId = storeId, query = query, libraryId = a.libraryId, page = a.page, text = a.text.take(2000), imageUrl = a.imageUrl,
                started = a.started, startedAt = parseStarted(a.started), modelKey = key, matchedItemId = match?.id, capturedAt = now, lastSeenAt = now))
            if (id > 0) n++
        }
        n
    }

    suspend fun updateAd(a: Ad) = db.ads().update(a)
    suspend fun deleteAd(a: Ad) = db.ads().delete(a)

    // ---------------- orders & goal ----------------

    suspend fun saveOrder(o: Order): Long {
        val now = System.currentTimeMillis()
        return if (o.id == 0L) db.orders().insert(o.copy(code = "ORD-" + settings.nextSeq("order_seq").toString().padStart(4, '0'), createdAt = now, updatedAt = now))
        else { db.orders().update(o.copy(updatedAt = now)); o.id }
    }

    suspend fun deleteOrder(o: Order) = db.orders().delete(o)

    suspend fun orderFromListing(l: Listing, customer: String, phone: String, channel: String): Long {
        val s = settings.current
        val price = l.price ?: 0
        return saveOrder(Order(code = "", listingId = l.id, title = l.title, customer = customer, phone = phone, channel = channel, salePrice = price, cost = l.cost ?: 0,
            delivery = s.deliveryCost + s.packaging, codFee = Pricing.pct(price, s.codFeeBp)))
    }

    fun goal(orders: List<Order>, listings: List<Listing>, s: AppSettings): GoalStats {
        val cal = Calendar.getInstance()
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH); val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1); cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val monthStart = cal.timeInMillis
        val month = orders.filter { it.updatedAt >= monthStart }
        val delivered = month.filter { it.status == OrderStatus.DELIVERED || it.status == OrderStatus.RETURNED }
        val earned = delivered.sumOf { it.profit }
        val pipeline = orders.filter { it.status in OrderStatus.open && it.status != OrderStatus.INQUIRY }.sumOf { it.profit }
        val hist = orders.filter { it.status == OrderStatus.DELIVERED }.map { it.profit }.filter { it > 0 }
        val live = listings.filter { it.price != null && it.cost != null }.map { Pricing.profitAt(it.price!!, CostModel.of(it.cost!!, s)) }.filter { it > 0 }
        val avg = when { hist.size >= 3 -> hist.average().toLong(); live.isNotEmpty() -> live.average().toLong(); else -> s.minProfit * 2 }
        val remaining = (s.targetPkrPaisa - earned).coerceAtLeast(0)
        val need = Goal.salesNeeded(remaining, avg).coerceAtMost(9_999)
        val daysLeft = (maxDay - dayOfMonth + 1).coerceAtLeast(1)
        return GoalStats(s.targetPkrPaisa, earned, pipeline, avg, need, need.toDouble() / daysLeft, delivered.count { it.status == OrderStatus.DELIVERED }, daysLeft)
    }

    suspend fun pruneOld() {
        val now = System.currentTimeMillis()
        db.events().prune(now - 90L * 86_400_000)
        db.prices().prune(now - 365L * 86_400_000)
    }

    companion object {
        private val dateFormats = listOf("d MMM yyyy", "MMM d, yyyy", "d MMMM yyyy", "MMMM d, yyyy", "dd/MM/yyyy")

        /** "12 Nov 2026" / "Nov 12, 2026" → millis. */
        fun parseStarted(text: String): Long? {
            val t = text.trim().substringBefore("·").trim()
            for (f in dateFormats) {
                val d = runCatching { SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }.parse(t) }.getOrNull()
                if (d != null) return d.time
            }
            return null
        }
    }
}
