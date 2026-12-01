package com.tayyab.marketplace.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Money is always stored in paisa (Rs 1 = 100). */

object StoreRole {
    const val SUPPLIER = "SUPPLIER"      // I buy from here after a customer orders (zero investment)
    const val COMPETITOR = "COMPETITOR"  // I compare my price with them
    const val BOTH = "BOTH"
    val all = listOf(BOTH, SUPPLIER, COMPETITOR)
    fun label(r: String) = when (r) { SUPPLIER -> "Supplier"; COMPETITOR -> "Competitor"; else -> "Supplier + Competitor" }
}

object Platform {
    const val AUTO = "AUTO"; const val SHOPIFY = "SHOPIFY"; const val WOO = "WOO"; const val MANUAL = "MANUAL"
    val all = listOf(AUTO, SHOPIFY, WOO, MANUAL)
    fun label(p: String) = when (p) { SHOPIFY -> "Shopify"; WOO -> "WooCommerce"; MANUAL -> "Manual"; else -> "Auto detect" }
}

/** Supplier / competitor store — the app's supplier database. */
@Entity(tableName = "stores")
data class Store(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val homeUrl: String,
    val platform: String = Platform.AUTO,
    val role: String = StoreRole.BOTH,
    val city: String = "",
    val phone: String = "",
    val adQuery: String = "",
    val fbPageId: String = "",
    val color: Long = 0xFFE9B949,
    val rating: Int = 4,
    val enabled: Boolean = true,
    val lastSyncAt: Long? = null,
    val lastError: String = "",
    val productCount: Int = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
) {
    val isSupplier get() = role != StoreRole.COMPETITOR
    val isCompetitor get() = role != StoreRole.SUPPLIER
}

/** A product in a store's online catalogue. */
@Entity(
    tableName = "items",
    indices = [Index(value = ["storeId", "key"], unique = true), Index("modelKey"), Index("lastChangedAt")]
)
data class Item(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val storeId: Long,
    val key: String,
    val title: String,
    val brand: String = "",
    val category: String = "",
    val modelKey: String = "",
    val url: String = "",
    val imageUrl: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val prevPrice: Long? = null,
    val available: Boolean = true,
    val firstSeen: Long = System.currentTimeMillis(),
    val lastSeen: Long = System.currentTimeMillis(),
    val lastChangedAt: Long? = null,
    val gone: Boolean = false,
    val sku: String = ""
) {
    val discountPct: Int get() = if (price == null || oldPrice == null || oldPrice <= price || oldPrice <= 0) 0 else (((oldPrice - price) * 100) / oldPrice).toInt()
}

@Entity(tableName = "item_prices", indices = [Index("itemId")])
data class ItemPrice(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemId: Long,
    val price: Long,
    val at: Long = System.currentTimeMillis()
)

/** Catalogue row joined with its store name. */
data class ItemRow(
    val id: Long,
    val storeId: Long,
    val storeName: String,
    val role: String,
    val title: String,
    val brand: String,
    val category: String,
    val modelKey: String,
    val url: String,
    val imageUrl: String,
    val price: Long?,
    val oldPrice: Long?,
    val prevPrice: Long?,
    val available: Boolean,
    val firstSeen: Long,
    val lastChangedAt: Long?,
    val sku: String = ""
) {
    val discountPct: Int get() = if (price == null || oldPrice == null || oldPrice <= price || oldPrice <= 0) 0 else (((oldPrice - price) * 100) / oldPrice).toInt()
}

object SignalSource {
    const val GOOGLE_TRENDS = "GOOGLE_TRENDS"
    const val GOOGLE_SEARCH = "GOOGLE_SEARCH"
    const val SEASON = "SEASON"
    const val FB_ADS = "FB_ADS"
    const val MY_KEYWORD = "MY_KEYWORD"
    fun label(s: String) = when (s) {
        GOOGLE_TRENDS -> "Google Trends"; GOOGLE_SEARCH -> "Google search"; SEASON -> "Season"; FB_ADS -> "FB Ads"; else -> "Mera keyword"
    }
}

/** A demand signal: a keyword people are searching / advertising right now. */
@Entity(tableName = "signals", indices = [Index("keyword"), Index("source")])
data class Signal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val source: String,
    val keyword: String,
    val score: Int,
    val detail: String = "",
    val url: String = "",
    val at: Long = System.currentTimeMillis()
)

/** An ad captured from the Meta Ad Library. */
@Entity(tableName = "ads", indices = [Index(value = ["libraryId"], unique = true), Index("storeId")])
data class Ad(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val storeId: Long? = null,
    val query: String = "",
    val libraryId: String,
    val page: String = "",
    val text: String,
    val imageUrl: String = "",
    val started: String = "",
    val startedAt: Long? = null,
    val modelKey: String = "",
    val matchedItemId: Long? = null,
    val starred: Boolean = false,
    val capturedAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis()
) {
    val daysRunning: Int get() = startedAt?.let { ((lastSeenAt - it) / 86_400_000L).toInt().coerceAtLeast(0) } ?: 0
}

object ListingStatus {
    const val DRAFT = "DRAFT"; const val LIVE = "LIVE"; const val PAUSED = "PAUSED"; const val SOLD_OUT = "SOLD_OUT"
    val all = listOf(DRAFT, LIVE, PAUSED, SOLD_OUT)
    fun label(s: String) = when (s) { DRAFT -> "Draft"; LIVE -> "Live"; PAUSED -> "Paused"; else -> "Sold out" }
}

/** A product in MY mini store. */
@Entity(tableName = "listings", indices = [Index(value = ["code"], unique = true), Index("supplierItemId")])
data class Listing(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val title: String,
    val brand: String = "",
    val model: String = "",
    val category: String = "",
    val description: String = "",
    val features: String = "",
    val images: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val cost: Long? = null,
    val supplierItemId: Long? = null,
    val supplierName: String = "",
    val supplierUrl: String = "",
    val marketLow: Long? = null,
    val marketStore: String = "",
    val demandScore: Int = 0,
    val oppScore: Int = 0,
    val status: String = ListingStatus.DRAFT,
    val waPostedAt: Long? = null,
    val fbPostedAt: Long? = null,
    val fbUrl: String = "",
    val posterFile: String = "",
    val videoFile: String = "",
    val inquiries: Int = 0,
    /** Process step this product is on: 2 = Details & price, 3 = Images, 4 = Market. */
    val stage: Int = 2,
    /** Platforms where it is live: one per line "PLATFORM|postedAt|url". */
    val platforms: String = "",
    /** Profit I want per sale (paisa); price = cost + profit + delivery + COD. */
    val myProfit: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val imageList: List<String> get() = images.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val featureList: List<String> get() = features.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val mainImage: String? get() = imageList.firstOrNull()
}

object OrderStatus {
    const val INQUIRY = "INQUIRY"
    const val CONFIRMED = "CONFIRMED"
    const val SUPPLIER_ORDERED = "SUPPLIER_ORDERED"
    const val SHIPPED = "SHIPPED"
    const val DELIVERED = "DELIVERED"
    const val RETURNED = "RETURNED"
    const val CANCELLED = "CANCELLED"
    val flow = listOf(INQUIRY, CONFIRMED, SUPPLIER_ORDERED, SHIPPED, DELIVERED)
    val all = flow + listOf(RETURNED, CANCELLED)
    val open = listOf(INQUIRY, CONFIRMED, SUPPLIER_ORDERED, SHIPPED)
    fun label(s: String) = when (s) {
        INQUIRY -> "Inquiry"; CONFIRMED -> "Confirmed"; SUPPLIER_ORDERED -> "Supplier se liya"; SHIPPED -> "Courier par"
        DELIVERED -> "Delivered"; RETURNED -> "Return"; else -> "Cancel"
    }
}

@Entity(tableName = "orders", indices = [Index("listingId"), Index(value = ["code"], unique = true)])
data class Order(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val listingId: Long? = null,
    val title: String = "",
    val customer: String = "",
    val phone: String = "",
    val city: String = "",
    val address: String = "",
    val channel: String = "WhatsApp",
    val qty: Int = 1,
    val salePrice: Long = 0,
    val cost: Long = 0,
    val delivery: Long = 0,
    val codFee: Long = 0,
    val otherCost: Long = 0,
    val advance: Long = 0,
    val status: String = OrderStatus.INQUIRY,
    val followUpAt: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val profit: Long get() = when (status) {
        OrderStatus.CANCELLED, OrderStatus.INQUIRY -> 0
        OrderStatus.RETURNED -> -(delivery * 2 + otherCost)
        else -> qty * (salePrice - cost) - delivery - codFee - otherCost
    }
}

object EventKind {
    const val PRICE_DROP = "PRICE_DROP"; const val PRICE_RISE = "PRICE_RISE"; const val NEW_ITEM = "NEW_ITEM"
    const val OUT = "OUT"; const val BACK = "BACK"; const val SALE = "SALE"
    const val MARGIN_RISK = "MARGIN_RISK"; const val UNDERCUT = "UNDERCUT"; const val HOT = "HOT"; const val AD = "AD"
    fun label(k: String) = when (k) {
        PRICE_DROP -> "Price kam"; PRICE_RISE -> "Price zyada"; NEW_ITEM -> "Naya product"; OUT -> "Stock khatam"; BACK -> "Stock wapas"
        SALE -> "Sale"; MARGIN_RISK -> "Profit khatre mein"; UNDERCUT -> "Competitor sasta"; HOT -> "Hot product"; AD -> "Naya ad"; else -> k
    }
}

@Entity(tableName = "events", indices = [Index("at"), Index("listingId")])
data class Event(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String,
    val detail: String = "",
    val storeId: Long? = null,
    val itemId: Long? = null,
    val listingId: Long? = null,
    val oldPrice: Long? = null,
    val newPrice: Long? = null,
    val read: Boolean = false,
    val at: Long = System.currentTimeMillis()
)


/** Where a product is live. Stored in Listing.platforms as lines "KEY|millis|url". */
object Platforms {
    const val WHATSAPP = "WHATSAPP"; const val MARKETPLACE = "MARKETPLACE"; const val INSTAGRAM = "INSTAGRAM"; const val FB_PAGE = "FB_PAGE"
    const val DARAZ = "DARAZ"; const val OLX = "OLX"; const val SHOPIFY = "SHOPIFY"; const val ETSY = "ETSY"
    val all = listOf(WHATSAPP, MARKETPLACE, INSTAGRAM, FB_PAGE, DARAZ, OLX, SHOPIFY, ETSY)
    fun label(k: String) = when (k) {
        WHATSAPP -> "WhatsApp"; MARKETPLACE -> "FB Marketplace"; INSTAGRAM -> "Instagram"; FB_PAGE -> "FB Page / Ads"
        DARAZ -> "Daraz"; OLX -> "OLX"; SHOPIFY -> "Shopify"; else -> "Etsy"
    }
    fun parse(s: String): Map<String, Pair<Long, String>> = s.lines().mapNotNull { line ->
        val p = line.split('|'); if (p.size < 2 || p[0].isBlank()) null else p[0] to ((p[1].toLongOrNull() ?: 0L) to p.drop(2).joinToString("|"))
    }.toMap()
    fun format(m: Map<String, Pair<Long, String>>) = m.entries.joinToString("\n") { "${it.key}|${it.value.first}|${it.value.second}" }
}
