package com.tayyab.marketplace.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

private const val ITEM_ROW = """SELECT i.id, i.storeId, s.name AS storeName, s.role AS role, i.title, i.brand, i.category, i.modelKey, i.url, i.imageUrl,
    i.price, i.oldPrice, i.prevPrice, i.available, i.firstSeen, i.lastChangedAt, i.sku FROM items i JOIN stores s ON s.id = i.storeId"""

@Dao
interface StoreDao {
    @Query("SELECT * FROM stores ORDER BY enabled DESC, name ASC") fun observe(): Flow<List<Store>>
    @Query("SELECT * FROM stores ORDER BY enabled DESC, name ASC") suspend fun all(): List<Store>
    @Query("SELECT * FROM stores WHERE id = :id") suspend fun get(id: Long): Store?
    @Query("SELECT * FROM stores WHERE id = :id") fun observe(id: Long): Flow<Store?>
    @Query("SELECT COUNT(*) FROM stores") suspend fun count(): Int
    @Insert suspend fun insert(s: Store): Long
    @Update suspend fun update(s: Store)
    @Delete suspend fun delete(s: Store)
}

@Dao
interface ItemDao {
    @Query("SELECT * FROM items WHERE storeId = :storeId") suspend fun forStore(storeId: Long): List<Item>
    @Query("SELECT * FROM items WHERE id = :id") suspend fun get(id: Long): Item?
    @Query("SELECT * FROM items WHERE id = :id") fun observe(id: Long): Flow<Item?>

    @Query(ITEM_ROW + """ WHERE i.gone = 0 AND s.enabled = 1 AND (:storeId = 0 OR i.storeId = :storeId)
        AND (:q = '' OR i.title LIKE '%' || :q || '%' OR i.brand LIKE '%' || :q || '%' OR i.category LIKE '%' || :q || '%' OR i.modelKey LIKE '%' || :qKey || '%')
        ORDER BY COALESCE(i.lastChangedAt, i.firstSeen) DESC LIMIT :limit""")
    fun search(storeId: Long, q: String, qKey: String, limit: Int): Flow<List<ItemRow>>

    @Query(ITEM_ROW + """ WHERE i.gone = 0 AND s.enabled = 1 AND (:q = '' OR i.title LIKE '%' || :q || '%' OR i.category LIKE '%' || :q || '%' OR i.brand LIKE '%' || :q || '%') LIMIT :limit""")
    suspend fun searchOnce(q: String, limit: Int): List<ItemRow>

    @Query(ITEM_ROW + " WHERE i.gone = 0 AND s.enabled = 1 AND i.modelKey LIKE '%' || :code || '%'")
    suspend fun byModel(code: String): List<ItemRow>

    @Query(ITEM_ROW + """ WHERE i.gone = 0 AND s.enabled = 1 AND s.role != 'COMPETITOR' AND i.available = 1 AND i.price BETWEEN :minP AND :maxP
        ORDER BY CASE WHEN i.oldPrice > i.price THEN 0 ELSE 1 END, COALESCE(i.lastChangedAt, i.firstSeen) DESC LIMIT :limit""")
    suspend fun supplierCandidates(minP: Long, maxP: Long, limit: Int): List<ItemRow>

    @Query(ITEM_ROW + " WHERE i.id = :id") suspend fun row(id: Long): ItemRow?

    @Query("SELECT COUNT(*) FROM items WHERE gone = 0") fun countFlow(): Flow<Int>
    @Insert suspend fun insertAll(items: List<Item>): List<Long>
    @Update suspend fun updateAll(items: List<Item>)
    @Query("DELETE FROM items WHERE storeId = :storeId") suspend fun deleteForStore(storeId: Long)
}

@Dao
interface ItemPriceDao {
    @Query("SELECT * FROM item_prices WHERE itemId = :itemId ORDER BY at ASC") fun observe(itemId: Long): Flow<List<ItemPrice>>
    @Query("SELECT * FROM item_prices WHERE itemId IN (:ids) ORDER BY at ASC") suspend fun forItems(ids: List<Long>): List<ItemPrice>
    @Insert suspend fun insertAll(p: List<ItemPrice>)
    @Query("DELETE FROM item_prices WHERE at < :before") suspend fun prune(before: Long)
}

@Dao
interface SignalDao {
    @Query("SELECT * FROM signals ORDER BY score DESC, at DESC") fun observe(): Flow<List<Signal>>
    @Query("SELECT * FROM signals ORDER BY score DESC") suspend fun all(): List<Signal>
    @Insert suspend fun insertAll(s: List<Signal>)
    @Query("DELETE FROM signals WHERE source = :source") suspend fun clearSource(source: String)
    @Query("DELETE FROM signals WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface AdDao {
    @Query("SELECT * FROM ads ORDER BY starred DESC, CASE WHEN startedAt IS NULL THEN 1 ELSE 0 END, startedAt ASC, lastSeenAt DESC") fun observe(): Flow<List<Ad>>
    @Query("SELECT * FROM ads") suspend fun all(): List<Ad>
    @Query("SELECT * FROM ads WHERE libraryId = :lib") suspend fun find(lib: String): Ad?
    @Query("SELECT COUNT(*) FROM ads") fun countFlow(): Flow<Int>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(a: Ad): Long
    @Update suspend fun update(a: Ad)
    @Delete suspend fun delete(a: Ad)
}

@Dao
interface ListingDao {
    @Query("SELECT * FROM listings ORDER BY CASE status WHEN 'LIVE' THEN 0 WHEN 'DRAFT' THEN 1 WHEN 'PAUSED' THEN 2 ELSE 3 END, updatedAt DESC") fun observe(): Flow<List<Listing>>
    @Query("SELECT * FROM listings") suspend fun all(): List<Listing>
    @Query("SELECT * FROM listings WHERE id = :id") fun observe(id: Long): Flow<Listing?>
    @Query("SELECT * FROM listings WHERE id = :id") suspend fun get(id: Long): Listing?
    @Query("SELECT * FROM listings WHERE supplierItemId = :itemId") suspend fun bySupplierItem(itemId: Long): List<Listing>
    @Query("UPDATE listings SET stage = :stage, updatedAt = :now WHERE id = :id") suspend fun setStage(id: Long, stage: Int, now: Long)
    @Query("UPDATE listings SET title = :title, features = :features, description = :description, cost = :cost, price = :price, oldPrice = :oldPrice, updatedAt = :now WHERE id = :id")
    suspend fun setDetails(id: Long, title: String, features: String, description: String, cost: Long?, price: Long?, oldPrice: Long?, now: Long)
    @Query("UPDATE listings SET images = :images, updatedAt = :now WHERE id = :id") suspend fun setImages(id: Long, images: String, now: Long)
    @Query("UPDATE listings SET posterFile = :f, updatedAt = :now WHERE id = :id") suspend fun setPoster(id: Long, f: String, now: Long)
    @Query("UPDATE listings SET videoFile = :f, updatedAt = :now WHERE id = :id") suspend fun setVideo(id: Long, f: String, now: Long)
    @Query("UPDATE listings SET platforms = :p, status = 'LIVE', stage = 4, updatedAt = :now WHERE id = :id") suspend fun setPlatforms(id: Long, p: String, now: Long)
    @Query("UPDATE listings SET myProfit = :profit, price = :price, updatedAt = :now WHERE id = :id") suspend fun setPrice(id: Long, profit: Long?, price: Long?, now: Long)
    @Insert suspend fun insert(l: Listing): Long
    @Update suspend fun update(l: Listing)
    @Delete suspend fun delete(l: Listing)
}

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY updatedAt DESC") fun observe(): Flow<List<Order>>
    @Query("SELECT * FROM orders") suspend fun all(): List<Order>
    @Query("SELECT * FROM orders WHERE id = :id") suspend fun get(id: Long): Order?
    @Insert suspend fun insert(o: Order): Long
    @Update suspend fun update(o: Order)
    @Delete suspend fun delete(o: Order)
}

@Dao
interface EventDao {
    @Query("SELECT * FROM events ORDER BY at DESC LIMIT :limit") fun observe(limit: Int): Flow<List<Event>>
    @Query("SELECT COUNT(*) FROM events WHERE read = 0") fun unread(): Flow<Int>
    @Insert suspend fun insertAll(e: List<Event>)
    @Query("UPDATE events SET read = 1") suspend fun markRead()
    @Query("DELETE FROM events WHERE at < :before") suspend fun prune(before: Long)
}

val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE listings ADD COLUMN stage INTEGER NOT NULL DEFAULT 2")
        db.execSQL("UPDATE listings SET stage = 4 WHERE waPostedAt IS NOT NULL OR fbPostedAt IS NOT NULL")
    }
}

val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE items ADD COLUMN sku TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE listings ADD COLUMN platforms TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE listings ADD COLUMN myProfit INTEGER")
    }
}

@Database(
    entities = [Store::class, Item::class, ItemPrice::class, Signal::class, Ad::class, Listing::class, Order::class, Event::class],
    version = 3,
    exportSchema = true
)
abstract class AppDb : RoomDatabase() {
    abstract fun stores(): StoreDao
    abstract fun items(): ItemDao
    abstract fun prices(): ItemPriceDao
    abstract fun signals(): SignalDao
    abstract fun ads(): AdDao
    abstract fun listings(): ListingDao
    abstract fun orders(): OrderDao
    abstract fun events(): EventDao

    companion object {
        fun build(context: Context): AppDb =
            Room.databaseBuilder(context.applicationContext, AppDb::class.java, "m360.db").addMigrations(MIGRATION_1_2, MIGRATION_2_3).build()
    }
}
