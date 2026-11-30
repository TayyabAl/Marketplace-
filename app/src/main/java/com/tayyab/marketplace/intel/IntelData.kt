package com.tayyab.marketplace.intel

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** How a competitor's full catalogue is read. AUTO tries Shopify, then WooCommerce. */
object RivalPlatform {
    const val AUTO = "AUTO"
    const val SHOPIFY = "SHOPIFY"
    const val WOO = "WOO"
    const val MANUAL = "MANUAL"
    val all = listOf(AUTO, SHOPIFY, WOO, MANUAL)
}

/** A competitor store: website catalogue + its Facebook page (for the Ad Library). */
@Entity(tableName = "rivals")
data class RivalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val homeUrl: String,
    val platform: String = RivalPlatform.AUTO,
    /** Search text for Meta Ad Library (page name or keyword). */
    val adQuery: String = "",
    /** Optional numeric Facebook page id for an exact Ad Library filter. */
    val fbPageId: String = "",
    val color: Long = 0xFF2563EB,
    val enabled: Boolean = true,
    val lastSyncAt: Long? = null,
    val lastError: String = "",
    val productCount: Int = 0,
    val sort: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** One product in a competitor's catalogue (latest known state). Money in paisa. */
@Entity(
    tableName = "rival_products",
    indices = [Index(value = ["rivalId", "key"], unique = true), Index("modelKey"), Index("myProductId")]
)
data class RivalProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rivalId: Long,
    /** Stable id inside the store (Shopify handle, WooCommerce id). */
    val key: String,
    val title: String,
    val brand: String = "",
    val category: String = "",
    /** Normalised model codes, space separated (e.g. "WF2542 HMW20MPB"). */
    val modelKey: String = "",
    val url: String = "",
    val imageUrl: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val prevPrice: Long? = null,
    val available: Boolean = true,
    val watched: Boolean = false,
    /** Linked product in my own catalogue (same item I sell). */
    val myProductId: Long? = null,
    val firstSeen: Long = System.currentTimeMillis(),
    val lastSeen: Long = System.currentTimeMillis(),
    val lastChangedAt: Long? = null,
    val gone: Boolean = false
) {
    val discountPct: Int
        get() = if (price == null || oldPrice == null || oldPrice <= price || oldPrice <= 0) 0 else (((oldPrice - price) * 100) / oldPrice).toInt()

    /** Change since the previous sync in basis points (negative = cheaper). */
    val changeBp: Long
        get() = if (price == null || prevPrice == null || prevPrice <= 0) 0 else (price - prevPrice) * 10_000 / prevPrice
}

@Entity(tableName = "rival_prices", indices = [Index("rivalProductId")])
data class RivalPriceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rivalProductId: Long,
    val price: Long,
    val oldPrice: Long? = null,
    val at: Long = System.currentTimeMillis()
)

object EventKind {
    const val NEW = "NEW"
    const val DROP = "DROP"
    const val RISE = "RISE"
    const val OUT = "OUT"
    const val BACK = "BACK"
    const val SALE = "SALE"
    const val AD = "AD"
    const val GONE = "GONE"

    fun label(k: String) = when (k) {
        NEW -> "Naya product"
        DROP -> "Price kam"
        RISE -> "Price zyada"
        OUT -> "Stock khatam"
        BACK -> "Stock wapas"
        SALE -> "Sale shuru"
        AD -> "Naya ad"
        GONE -> "Website se hata"
        else -> k
    }
}

/** A change detected in a competitor's catalogue or ads. */
@Entity(tableName = "rival_events", indices = [Index("rivalId"), Index("rivalProductId"), Index("at")])
data class RivalEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rivalId: Long,
    val rivalProductId: Long? = null,
    val kind: String,
    val title: String,
    val oldPrice: Long? = null,
    val newPrice: Long? = null,
    val read: Boolean = false,
    val at: Long = System.currentTimeMillis()
)

/** An ad captured from the Meta Ad Library. */
@Entity(tableName = "rival_ads", indices = [Index("rivalId"), Index(value = ["rivalId", "libraryId"], unique = true)])
data class AdEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val rivalId: Long,
    val libraryId: String,
    val text: String,
    val imageUrl: String = "",
    val started: String = "",
    val modelKey: String = "",
    val matchedRivalProductId: Long? = null,
    val myProductId: Long? = null,
    val starred: Boolean = false,
    val capturedAt: Long = System.currentTimeMillis(),
    val lastSeenAt: Long = System.currentTimeMillis()
)

object PosterFormat {
    const val STATUS = "STATUS"      // WhatsApp / FB / Insta status 9:16
    const val SQUARE = "SQUARE"      // Marketplace 1:1
    const val PORTRAIT = "PORTRAIT"  // Feed 4:5
    val all = listOf(STATUS, SQUARE, PORTRAIT)
    fun label(f: String) = when (f) { STATUS -> "WhatsApp Status 9:16"; SQUARE -> "Marketplace 1:1"; else -> "Feed post 4:5" }
    fun size(f: String): Pair<Int, Int> = when (f) { STATUS -> 1080 to 1920; SQUARE -> 1080 to 1080; else -> 1080 to 1350 }
}

/** A saved poster design; re-rendered automatically when the linked price changes. */
@Entity(tableName = "posters", indices = [Index("productId"), Index("rivalProductId")])
data class PosterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val productId: Long? = null,
    val rivalProductId: Long? = null,
    val format: String = PosterFormat.STATUS,
    val template: String = "midnight_gold",
    val title: String = "",
    val subtitle: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val badge: String = "",
    val bullets: String = "",
    val imageRef: String = "",
    val cutout: Boolean = false,
    /** Last rendered file (absolute path). */
    val file: String = "",
    val autoUpdate: Boolean = true,
    val outdated: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class RivalProductRow(
    val id: Long,
    val rivalId: Long,
    val rivalName: String,
    val title: String,
    val brand: String,
    val modelKey: String,
    val url: String,
    val imageUrl: String,
    val price: Long?,
    val oldPrice: Long?,
    val prevPrice: Long?,
    val available: Boolean,
    val watched: Boolean,
    val myProductId: Long?,
    val lastChangedAt: Long?,
    val firstSeen: Long
)

@Dao
interface RivalDao {
    @Query("SELECT * FROM rivals ORDER BY sort ASC, id ASC")
    fun observeAll(): Flow<List<RivalEntity>>

    @Query("SELECT * FROM rivals ORDER BY sort ASC, id ASC")
    suspend fun all(): List<RivalEntity>

    @Query("SELECT * FROM rivals WHERE id = :id")
    suspend fun get(id: Long): RivalEntity?

    @Query("SELECT * FROM rivals WHERE id = :id")
    fun observe(id: Long): Flow<RivalEntity?>

    @Query("SELECT COUNT(*) FROM rivals")
    suspend fun count(): Int

    @Insert
    suspend fun insert(r: RivalEntity): Long

    @Update
    suspend fun update(r: RivalEntity)

    @Delete
    suspend fun delete(r: RivalEntity)
}

@Dao
interface RivalProductDao {
    @Query("SELECT * FROM rival_products WHERE rivalId = :rivalId")
    suspend fun forRival(rivalId: Long): List<RivalProductEntity>

    @Query("SELECT * FROM rival_products WHERE id = :id")
    suspend fun get(id: Long): RivalProductEntity?

    @Query("SELECT * FROM rival_products WHERE id = :id")
    fun observe(id: Long): Flow<RivalProductEntity?>

    @Query(
        """SELECT rp.id, rp.rivalId, r.name AS rivalName, rp.title, rp.brand, rp.modelKey, rp.url, rp.imageUrl, rp.price, rp.oldPrice,
        rp.prevPrice, rp.available, rp.watched, rp.myProductId, rp.lastChangedAt, rp.firstSeen
        FROM rival_products rp JOIN rivals r ON r.id = rp.rivalId
        WHERE rp.gone = 0 AND (:rivalId = 0 OR rp.rivalId = :rivalId)
        AND (:q = '' OR rp.title LIKE '%' || :q || '%' OR rp.modelKey LIKE '%' || :qKey || '%' OR rp.brand LIKE '%' || :q || '%')
        ORDER BY CASE WHEN rp.watched = 1 THEN 0 ELSE 1 END, COALESCE(rp.lastChangedAt, rp.firstSeen) DESC
        LIMIT :limit"""
    )
    fun search(rivalId: Long, q: String, qKey: String, limit: Int): Flow<List<RivalProductRow>>

    @Query(
        """SELECT rp.id, rp.rivalId, r.name AS rivalName, rp.title, rp.brand, rp.modelKey, rp.url, rp.imageUrl, rp.price, rp.oldPrice,
        rp.prevPrice, rp.available, rp.watched, rp.myProductId, rp.lastChangedAt, rp.firstSeen
        FROM rival_products rp JOIN rivals r ON r.id = rp.rivalId
        WHERE rp.gone = 0 AND rp.modelKey LIKE '%' || :code || '%'"""
    )
    suspend fun byModelCode(code: String): List<RivalProductRow>

    @Query(
        """SELECT rp.id, rp.rivalId, r.name AS rivalName, rp.title, rp.brand, rp.modelKey, rp.url, rp.imageUrl, rp.price, rp.oldPrice,
        rp.prevPrice, rp.available, rp.watched, rp.myProductId, rp.lastChangedAt, rp.firstSeen
        FROM rival_products rp JOIN rivals r ON r.id = rp.rivalId
        WHERE rp.gone = 0 AND (rp.watched = 1 OR rp.myProductId IS NOT NULL)
        ORDER BY COALESCE(rp.lastChangedAt, rp.firstSeen) DESC"""
    )
    fun observeWatched(): Flow<List<RivalProductRow>>

    @Query("SELECT * FROM rival_products WHERE myProductId = :productId AND gone = 0")
    suspend fun linkedTo(productId: Long): List<RivalProductEntity>

    @Query("SELECT * FROM rival_products WHERE myProductId = :productId AND gone = 0")
    fun observeLinkedTo(productId: Long): Flow<List<RivalProductEntity>>

    @Query("SELECT COUNT(*) FROM rival_products WHERE gone = 0")
    fun countFlow(): Flow<Int>

    @Query("SELECT COUNT(*) FROM rival_products WHERE gone = 0 AND (watched = 1 OR myProductId IS NOT NULL)")
    fun watchedCount(): Flow<Int>

    @Insert
    suspend fun insertAll(items: List<RivalProductEntity>): List<Long>

    @Update
    suspend fun updateAll(items: List<RivalProductEntity>)

    @Update
    suspend fun update(item: RivalProductEntity)

    @Query("UPDATE rival_products SET watched = :watched WHERE id = :id")
    suspend fun setWatched(id: Long, watched: Boolean)

    @Query("UPDATE rival_products SET myProductId = :productId, watched = 1 WHERE id = :id")
    suspend fun link(id: Long, productId: Long?)

    @Query("DELETE FROM rival_products WHERE rivalId = :rivalId")
    suspend fun deleteForRival(rivalId: Long)
}

@Dao
interface RivalPriceDao {
    @Query("SELECT * FROM rival_prices WHERE rivalProductId = :id ORDER BY at ASC")
    fun observeFor(id: Long): Flow<List<RivalPriceEntity>>

    @Insert
    suspend fun insertAll(items: List<RivalPriceEntity>)

    @Query("DELETE FROM rival_prices WHERE at < :before")
    suspend fun prune(before: Long)
}

@Dao
interface RivalEventDao {
    @Query("SELECT * FROM rival_events WHERE (:rivalId = 0 OR rivalId = :rivalId) AND (:kind = '' OR kind = :kind) ORDER BY at DESC LIMIT :limit")
    fun observe(rivalId: Long, kind: String, limit: Int): Flow<List<RivalEventEntity>>

    @Query("SELECT COUNT(*) FROM rival_events WHERE read = 0")
    fun unreadCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM rival_events WHERE at >= :since AND kind = :kind")
    fun countSince(since: Long, kind: String): Flow<Int>

    @Insert
    suspend fun insertAll(items: List<RivalEventEntity>)

    @Query("UPDATE rival_events SET read = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM rival_events WHERE at < :before")
    suspend fun prune(before: Long)

    @Query("DELETE FROM rival_events WHERE rivalId = :rivalId")
    suspend fun deleteForRival(rivalId: Long)
}

@Dao
interface AdDao {
    @Query("SELECT * FROM rival_ads WHERE (:rivalId = 0 OR rivalId = :rivalId) ORDER BY starred DESC, lastSeenAt DESC")
    fun observe(rivalId: Long): Flow<List<AdEntity>>

    @Query("SELECT * FROM rival_ads WHERE rivalId = :rivalId AND libraryId = :libraryId")
    suspend fun find(rivalId: Long, libraryId: String): AdEntity?

    @Query("SELECT COUNT(*) FROM rival_ads")
    fun countFlow(): Flow<Int>

    @Insert
    suspend fun insert(a: AdEntity): Long

    @Update
    suspend fun update(a: AdEntity)

    @Delete
    suspend fun delete(a: AdEntity)

    @Query("DELETE FROM rival_ads WHERE rivalId = :rivalId")
    suspend fun deleteForRival(rivalId: Long)
}

@Dao
interface PosterDao {
    @Query("SELECT * FROM posters ORDER BY outdated DESC, updatedAt DESC")
    fun observeAll(): Flow<List<PosterEntity>>

    @Query("SELECT * FROM posters WHERE id = :id")
    suspend fun get(id: Long): PosterEntity?

    @Query("SELECT * FROM posters WHERE autoUpdate = 1 AND (productId = :productId OR (:rivalProductId > 0 AND rivalProductId = :rivalProductId))")
    suspend fun linked(productId: Long, rivalProductId: Long): List<PosterEntity>

    @Query("SELECT * FROM posters")
    suspend fun all(): List<PosterEntity>

    @Query("SELECT COUNT(*) FROM posters WHERE outdated = 1")
    fun outdatedCount(): Flow<Int>

    @Insert
    suspend fun insert(p: PosterEntity): Long

    @Update
    suspend fun update(p: PosterEntity)

    @Delete
    suspend fun delete(p: PosterEntity)
}
