package com.tayyab.marketplace.intel

import androidx.room.withTransaction
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.MarketDb
import com.tayyab.marketplace.data.ProductDraft
import com.tayyab.marketplace.data.Repository
import com.tayyab.marketplace.domain.PricingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** A watched/linked competitor product that changed in the last sync. */
data class WatchedChange(
    val rival: RivalEntity,
    val item: RivalProductEntity,
    val kind: String,
    val oldPrice: Long?,
    val newPrice: Long?,
    val suggestion: PriceSuggestion?
)

data class SyncReport(
    val rival: RivalEntity,
    val ok: Boolean,
    val message: String,
    val total: Int = 0,
    val added: Int = 0,
    val drops: Int = 0,
    val rises: Int = 0,
    val out: Int = 0,
    val back: Int = 0,
    val sales: Int = 0,
    val watched: List<WatchedChange> = emptyList()
) {
    val changes: Int get() = added + drops + rises + out + back + sales
    fun summary(): String = buildList {
        if (drops > 0) add("$drops price kam")
        if (rises > 0) add("$rises price zyada")
        if (added > 0) add("$added naye")
        if (sales > 0) add("$sales sale")
        if (out > 0) add("$out stock khatam")
        if (back > 0) add("$back stock wapas")
    }.joinToString(" • ").ifBlank { "Koi tabdeeli nahi" }
}

/** My product vs the market: what I should charge now. */
data class PriceSuggestion(
    val productId: Long,
    val productTitle: String,
    val myPrice: Long?,
    val cost: Long?,
    val marketLow: Long?,
    val marketLowStore: String,
    val suggested: Long?,
    val profitAtSuggested: Long?,
    val note: String
)

/** One store's offer in the price matrix. */
data class MatrixCell(val row: RivalProductRow, val score: Int)

data class MatrixResult(
    val query: String,
    val codes: List<String>,
    val cells: List<MatrixCell>
) {
    val available get() = cells.filter { it.row.available && it.row.price != null }
    val lowest get() = available.minByOrNull { it.row.price!! }
    val highest get() = available.maxByOrNull { it.row.price!! }
}

data class CapturedAd(val libraryId: String, val text: String, val imageUrl: String, val started: String)

class IntelRepository(private val db: MarketDb, private val repo: Repository) {

    fun rivals(): Flow<List<RivalEntity>> = db.rivals().observeAll()
    fun rival(id: Long): Flow<RivalEntity?> = db.rivals().observe(id)
    suspend fun getRival(id: Long) = db.rivals().get(id)
    fun events(rivalId: Long = 0, kind: String = "", limit: Int = 200) = db.rivalEvents().observe(rivalId, kind, limit)
    fun unreadEvents() = db.rivalEvents().unreadCount()
    fun eventsSince(since: Long, kind: String) = db.rivalEvents().countSince(since, kind)
    suspend fun markEventsRead() = db.rivalEvents().markAllRead()
    fun search(rivalId: Long, q: String, limit: Int = 300): Flow<List<RivalProductRow>> =
        db.rivalProducts().search(rivalId, q.trim(), q.uppercase().replace(Regex("[^A-Z0-9]"), ""), limit)
    fun watched() = db.rivalProducts().observeWatched()
    fun catalogCount() = db.rivalProducts().countFlow()
    fun watchedCount() = db.rivalProducts().watchedCount()
    fun product(id: Long) = db.rivalProducts().observe(id)
    suspend fun getProduct(id: Long) = db.rivalProducts().get(id)
    fun history(id: Long) = db.rivalPrices().observeFor(id)
    fun linkedTo(productId: Long) = db.rivalProducts().observeLinkedTo(productId)
    fun ads(rivalId: Long = 0) = db.ads().observe(rivalId)
    fun adCount() = db.ads().countFlow()
    fun posters() = db.posters().observeAll()
    suspend fun poster(id: Long) = db.posters().get(id)

    // ---------- Rivals ----------

    suspend fun ensureDefaultRivals() {
        if (db.rivals().count() > 0) return
        val defaults = listOf(
            RivalEntity(name = "Japan Electronics", homeUrl = "https://japanelectronics.com.pk", platform = RivalPlatform.SHOPIFY, adQuery = "Japan Electronics", color = 0xFFDC2626, sort = 0),
            RivalEntity(name = "Umar Electronics", homeUrl = "https://umarelectronics.pk", platform = RivalPlatform.AUTO, adQuery = "Umar Electronics", color = 0xFF2563EB, sort = 1),
            RivalEntity(name = "Bismillah Electronics", homeUrl = "https://bismillahelectronics.pk", platform = RivalPlatform.SHOPIFY, adQuery = "Bismillah Electronics", color = 0xFF059669, sort = 2)
        )
        defaults.forEach { db.rivals().insert(it) }
    }

    suspend fun saveRival(r: RivalEntity): Long = if (r.id == 0L) db.rivals().insert(r) else { db.rivals().update(r); r.id }

    suspend fun deleteRival(r: RivalEntity) = db.withTransaction {
        db.rivalProducts().deleteForRival(r.id)
        db.rivalEvents().deleteForRival(r.id)
        db.ads().deleteForRival(r.id)
        db.rivals().delete(r)
    }

    // ---------- Catalogue sync ----------

    suspend fun syncAll(onlyEnabled: Boolean = true, progress: (String) -> Unit = {}): List<SyncReport> =
        db.rivals().all().filter { !onlyEnabled || it.enabled }.filter { it.platform != RivalPlatform.MANUAL }.map { r ->
            progress(r.name)
            sync(r) { page, n -> progress("${r.name}: page $page • $n products") }
        }

    suspend fun sync(rival: RivalEntity, progress: (Int, Int) -> Unit = { _, _ -> }): SyncReport = withContext(Dispatchers.IO) {
        val result = CatalogReader.read(rival.homeUrl, rival.platform, progress = progress)
        val now = System.currentTimeMillis()
        if (result is CatalogResult.Error) {
            db.rivals().update(rival.copy(lastError = result.message.take(300)))
            return@withContext SyncReport(rival, false, result.message)
        }
        result as CatalogResult.Ok
        val threshold = repo.settings.current.alertThresholdBp.coerceAtLeast(1)
        val firstSync = rival.lastSyncAt == null
        val existing = db.rivalProducts().forRival(rival.id).associateBy { it.key }
        val inserts = ArrayList<RivalProductEntity>()
        val updates = ArrayList<RivalProductEntity>()
        val events = ArrayList<RivalEventEntity>()
        val prices = ArrayList<RivalPriceEntity>()
        val watchedChanges = ArrayList<WatchedChange>()
        var added = 0; var drops = 0; var rises = 0; var outs = 0; var backs = 0; var sales = 0
        val seen = HashSet<String>()

        for (item in result.items) {
            val it = item
            seen += it.key
            val old = existing[it.key]
            val modelKey = ModelCodes.key(it.title)
            if (old == null) {
                inserts += RivalProductEntity(
                    rivalId = rival.id, key = it.key, title = it.title, brand = it.brand, category = it.category,
                    modelKey = modelKey, url = it.url, imageUrl = it.imageUrl, price = it.price, oldPrice = it.oldPrice,
                    available = it.available, firstSeen = now, lastSeen = now
                )
                if (!firstSync) {
                    added++
                    events += RivalEventEntity(rivalId = rival.id, kind = EventKind.NEW, title = it.title, newPrice = it.price, at = now)
                }
                continue
            }
            var kind: String? = null
            var changed = false
            var prev = old.prevPrice
            var changedAt = old.lastChangedAt
            if (it.price != null && old.price != null && it.price != old.price) {
                val bp = (it.price - old.price) * 10_000 / old.price
                if (abs(bp) >= threshold) {
                    kind = if (bp < 0) EventKind.DROP else EventKind.RISE
                    if (bp < 0) drops++ else rises++
                }
                prev = old.price; changedAt = now; changed = true
                prices += RivalPriceEntity(rivalProductId = old.id, price = it.price, oldPrice = it.oldPrice, at = now)
            } else if (it.price != null && old.price == null) {
                prices += RivalPriceEntity(rivalProductId = old.id, price = it.price, oldPrice = it.oldPrice, at = now)
                changed = true
            }
            if (old.available && !it.available) { kind = kind ?: EventKind.OUT; outs++; changed = true; changedAt = now }
            if (!old.available && it.available) { kind = kind ?: EventKind.BACK; backs++; changed = true; changedAt = now }
            if (kind == null && it.oldPrice != null && old.oldPrice == null && it.price != null) {
                kind = EventKind.SALE; sales++; changedAt = now
            }
            if (kind != null) {
                events += RivalEventEntity(rivalId = rival.id, rivalProductId = old.id, kind = kind, title = it.title, oldPrice = old.price, newPrice = it.price, at = now)
            }
            val upd = old.copy(
                title = it.title, brand = it.brand.ifBlank { old.brand }, category = it.category.ifBlank { old.category },
                modelKey = modelKey, url = it.url.ifBlank { old.url }, imageUrl = it.imageUrl.ifBlank { old.imageUrl },
                price = it.price ?: old.price, oldPrice = it.oldPrice, prevPrice = prev, available = it.available,
                lastSeen = now, lastChangedAt = changedAt, gone = false
            )
            updates += upd
            if (kind != null && (old.watched || old.myProductId != null)) {
                watchedChanges += WatchedChange(rival, upd, kind, old.price, it.price, null)
            }
        }

        // Products that disappeared from the website (only when the whole catalogue was read)
        if (!result.partial) {
            existing.values.filter { it.key !in seen && !it.gone }.forEach { g ->
                updates += g.copy(gone = true, lastChangedAt = now)
                if (g.watched || g.myProductId != null) {
                    events += RivalEventEntity(rivalId = rival.id, rivalProductId = g.id, kind = EventKind.GONE, title = g.title, oldPrice = g.price, at = now)
                }
            }
        }

        db.withTransaction {
            if (inserts.isNotEmpty()) {
                val ids = db.rivalProducts().insertAll(inserts)
                val firstPrices = inserts.mapIndexedNotNull { i, p -> p.price?.let { RivalPriceEntity(rivalProductId = ids[i], price = it, oldPrice = p.oldPrice, at = now) } }
                if (firstPrices.isNotEmpty()) db.rivalPrices().insertAll(firstPrices)
                // attach ids to NEW events
                if (!firstSync) {
                    val byTitle = inserts.mapIndexed { i, p -> p.title to ids[i] }.toMap()
                    for (i in events.indices) {
                        val e = events[i]
                        if (e.kind == EventKind.NEW && e.rivalProductId == null) events[i] = e.copy(rivalProductId = byTitle[e.title])
                    }
                }
            }
            if (updates.isNotEmpty()) updates.chunked(400).forEach { db.rivalProducts().updateAll(it) }
            if (prices.isNotEmpty()) db.rivalPrices().insertAll(prices)
            if (events.isNotEmpty()) db.rivalEvents().insertAll(events)
            db.rivals().update(
                rival.copy(
                    platform = if (rival.platform == RivalPlatform.AUTO) result.platform else rival.platform,
                    lastSyncAt = now, lastError = if (result.partial) "Catalogue ka kuch hissa parha gaya (website ne baqi pages nahi diye)." else "",
                    productCount = existing.size - existing.values.count { it.gone } + inserts.size
                )
            )
        }

        // Price suggestions for my linked products + mark their posters outdated
        val withSuggestions = watchedChanges.map { c ->
            val pid = c.item.myProductId
            if (pid != null) {
                markPostersOutdated(pid, c.item.id)
                c.copy(suggestion = runCatching { suggest(pid) }.getOrNull())
            } else {
                markPostersOutdated(0, c.item.id)
                c
            }
        }
        SyncReport(
            rival, true,
            if (firstSync) "${result.items.size} products parhe gaye — ab har tabdeeli ka pata chalega." else "Sync mukammal",
            total = result.items.size, added = added, drops = drops, rises = rises, out = outs, back = backs, sales = sales,
            watched = withSuggestions
        )
    }

    suspend fun prune() {
        val cutoff = System.currentTimeMillis() - 120L * 24 * 3600 * 1000
        db.rivalEvents().prune(cutoff)
        db.rivalPrices().prune(System.currentTimeMillis() - 365L * 24 * 3600 * 1000)
    }

    // ---------- Watch, link & pricing ----------

    suspend fun setWatched(id: Long, watched: Boolean) = db.rivalProducts().setWatched(id, watched)

    suspend fun link(rivalProductId: Long, productId: Long?) {
        db.rivalProducts().link(rivalProductId, productId)
        if (productId != null) {
            val rp = db.rivalProducts().get(rivalProductId) ?: return
            val p = repo.getProduct(productId) ?: return
            if (p.marketPrice == null || (rp.price != null && rp.available && rp.price < p.marketPrice)) {
                repo.saveProduct(p.copy(marketPrice = rp.price))
            }
        }
    }

    /** Creates my own product from a competitor item (title, brand, image, their price as market price). */
    suspend fun importAsMyProduct(rp: RivalProductEntity, rivalName: String, myPrice: Long? = null, costIsTheirPrice: Boolean = true): Long {
        val codes = ModelCodes.extract(rp.title)
        val id = repo.createProduct(
            ProductDraft(
                title = rp.title, brand = rp.brand, model = codes.firstOrNull().orEmpty(),
                images = listOfNotNull(rp.imageUrl.ifBlank { null }),
                sourceSite = if (costIsTheirPrice) rivalName else "", sourceUrl = if (costIsTheirPrice) rp.url else "",
                sourcePrice = if (costIsTheirPrice) rp.price else null, sourceOldPrice = if (costIsTheirPrice) rp.oldPrice else null,
                myPrice = myPrice, notes = "Competitor: $rivalName ${rp.url}"
            )
        )
        repo.getProduct(id)?.let { repo.saveProduct(it.copy(marketPrice = rp.price)) }
        link(rp.id, id)
        return id
    }

    /** What should I charge for my product given its cost and the cheapest competitor right now? */
    suspend fun suggest(productId: Long): PriceSuggestion? {
        val p = repo.getProduct(productId) ?: return null
        val linked = db.rivalProducts().linkedTo(productId).filter { it.available && it.price != null }
        val low = linked.minByOrNull { it.price!! }
        val lowStore = low?.let { db.rivals().get(it.rivalId)?.name }.orEmpty()
        val cost = p.costBasis ?: repo.bestCost(productId)
        val s = repo.settings.current
        if (cost != null) {
            val res = PricingEngine.calculate(repo.pricingInput(cost, s, low?.price))
            val comp = res.options.firstOrNull { it.key == "COMP" } ?: res.recommended
            val pick = if (low != null) comp else res.recommended
            return PriceSuggestion(
                productId, p.title, p.myPrice, cost, low?.price, lowStore, pick.price, pick.profit,
                res.warning ?: if (low != null) "$lowStore se thora kam rakhein — profit ${Money.format(pick.profit)}" else "Recommended margin par"
            )
        }
        if (low?.price != null) {
            val step = maxOf(s.roundStep, 10_000L)
            val undercut = ((low.price - 1) / step) * step
            return PriceSuggestion(productId, p.title, p.myPrice, null, low.price, lowStore, undercut, null,
                "Cost likhein to profit bhi dikhega. $lowStore se ${Money.format(low.price - undercut)} kam.")
        }
        return PriceSuggestion(productId, p.title, p.myPrice, null, null, "", null, null, "Koi competitor price link nahi.")
    }

    /** Finds competitor items that are almost certainly the same product (strong model code). */
    suspend fun autoLink(productId: Long, minScore: Int = 94): Int {
        val p = repo.getProduct(productId) ?: return 0
        val key = ModelCodes.key(p.title + " " + p.model)
        val strong = ModelCodes.strong(key.split(' ').filter { it.isNotBlank() })
        if (strong.isEmpty()) return 0
        var n = 0
        strong.take(3).flatMap { db.rivalProducts().byModelCode(it) }.distinctBy { it.id }.forEach { r ->
            val sc = ModelCodes.score(p.title, key, p.brand, r.title, r.modelKey, r.brand)
            if (sc >= minScore && r.myProductId == null) { link(r.id, productId); n++ }
        }
        return n
    }

    // ---------- Price matrix ----------

    suspend fun matrix(query: String): MatrixResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        val codes = ModelCodes.extract(q)
        val qKey = codes.joinToString(" ")
        val candidates = LinkedHashMap<Long, RivalProductRow>()
        ModelCodes.strong(codes).take(3).forEach { c -> db.rivalProducts().byModelCode(c).forEach { candidates[it.id] = it } }
        if (candidates.size < 3) {
            val words = q.split(Regex("\\s+")).filter { it.length > 2 }
            val probe = words.maxByOrNull { it.length } ?: q
            search(0, probe, 400).first().forEach { candidates[it.id] = it }
        }
        val scored = candidates.values.map { MatrixCell(it, ModelCodes.score(q, qKey, "", it.title, it.modelKey, it.brand)) }
            .filter { it.score >= 35 }
        // best match per store
        val best = scored.groupBy { it.row.rivalId }.mapNotNull { (_, list) -> list.maxWithOrNull(compareBy<MatrixCell> { it.score }.thenBy { -(it.row.price ?: Long.MAX_VALUE) }) }
            .sortedWith(compareBy<MatrixCell> { if (it.row.available && it.row.price != null) 0 else 1 }.thenBy { it.row.price ?: Long.MAX_VALUE })
        MatrixResult(q, codes, best)
    }

    /** Same product at other stores, for a competitor item. */
    suspend fun matrixFor(rivalProductId: Long): MatrixResult {
        val rp = db.rivalProducts().get(rivalProductId) ?: return MatrixResult("", emptyList(), emptyList())
        return matrix(rp.title)
    }

    // ---------- Ads ----------

    /** Saves ads captured from the Ad Library page; returns the number of new ads. */
    suspend fun saveAds(rivalId: Long, ads: List<CapturedAd>): Int = withContext(Dispatchers.IO) {
        var n = 0
        val now = System.currentTimeMillis()
        val myProducts = repo.db.products().all()
        for (a in ads) {
            if (a.libraryId.isBlank()) continue
            val key = ModelCodes.key(a.text)
            val existing = db.ads().find(rivalId, a.libraryId)
            if (existing != null) {
                db.ads().update(existing.copy(lastSeenAt = now, text = a.text.ifBlank { existing.text }, imageUrl = a.imageUrl.ifBlank { existing.imageUrl }))
                continue
            }
            var matched: Long? = null
            var mine: Long? = null
            val strong = ModelCodes.strong(key.split(' ').filter { it.isNotBlank() })
            if (strong.isNotEmpty()) {
                val rows = strong.take(3).flatMap { db.rivalProducts().byModelCode(it) }
                matched = (rows.firstOrNull { it.rivalId == rivalId } ?: rows.firstOrNull())?.id
                mine = myProducts.firstOrNull { p -> val pk = ModelCodes.key(p.title + " " + p.model); strong.any { pk.contains(it) } }?.id
            }
            db.ads().insert(AdEntity(rivalId = rivalId, libraryId = a.libraryId, text = a.text.take(2000), imageUrl = a.imageUrl, started = a.started,
                modelKey = key, matchedRivalProductId = matched, myProductId = mine, capturedAt = now, lastSeenAt = now))
            db.rivalEvents().insertAll(listOf(RivalEventEntity(rivalId = rivalId, rivalProductId = matched, kind = EventKind.AD,
                title = a.text.lineSequence().firstOrNull { it.isNotBlank() }?.take(120) ?: "Ad ${a.libraryId}", at = now)))
            n++
        }
        n
    }

    suspend fun updateAd(a: AdEntity) = db.ads().update(a)
    suspend fun deleteAd(a: AdEntity) = db.ads().delete(a)

    // ---------- Posters ----------

    suspend fun savePoster(p: PosterEntity): Long = if (p.id == 0L) db.posters().insert(p) else { db.posters().update(p); p.id }
    suspend fun deletePoster(p: PosterEntity) = db.posters().delete(p)
    suspend fun allPosters() = db.posters().all()
    fun outdatedPosters() = db.posters().outdatedCount()

    suspend fun markPostersOutdated(productId: Long, rivalProductId: Long) {
        db.posters().linked(productId, rivalProductId).forEach { db.posters().update(it.copy(outdated = true)) }
    }
}
