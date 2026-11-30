package com.tayyab.marketplace.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.tayyab.marketplace.MainActivity
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.R
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.Event
import com.tayyab.marketplace.data.EventKind
import com.tayyab.marketplace.engine.Opportunity
import java.util.concurrent.TimeUnit

object Notifier {
    const val CH_STORE = "my_store"
    const val CH_HOT = "hot_products"
    const val EXTRA_LISTING = "listingId"
    const val EXTRA_ITEM = "itemId"

    fun channels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH_STORE) == null) nm.createNotificationChannel(
            NotificationChannel(CH_STORE, "Mere products ki price", NotificationManager.IMPORTANCE_HIGH).apply { description = "Supplier / competitor price badli — apni price update karein" })
        if (nm.getNotificationChannel(CH_HOT) == null) nm.createNotificationChannel(
            NotificationChannel(CH_HOT, "Hot products", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Naye trending, zero-investment products" })
    }

    private fun allowed(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun pi(ctx: Context, code: Int, fill: Intent.() -> Unit) = PendingIntent.getActivity(ctx, code,
        Intent(ctx, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP; fill() },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun store(ctx: Context, events: List<Event>) {
        if (events.isEmpty() || !allowed(ctx)) return
        channels(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        try {
            events.take(8).forEach { e ->
                val id = 800_000 + ((e.listingId ?: 0L) % 90_000).toInt() * 3 + e.kind.length % 3
                val title = when (e.kind) {
                    EventKind.UNDERCUT -> "⚠ Competitor sasta ho gaya"
                    EventKind.MARGIN_RISK -> "⚠ Profit khatre mein"
                    EventKind.OUT -> "⛔ Supplier stock khatam"
                    EventKind.PRICE_DROP -> "⬇ Supplier ne price kam ki — profit barh gaya"
                    else -> EventKind.label(e.kind)
                }
                val text = listOf(e.title, e.detail).filter { it.isNotBlank() }.joinToString("\n")
                nm.notify(id, NotificationCompat.Builder(ctx, CH_STORE).setSmallIcon(R.drawable.ic_stat_tag)
                    .setContentTitle(title).setContentText(e.title).setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
                    .setContentIntent(pi(ctx, id) { e.listingId?.let { putExtra(EXTRA_LISTING, it) } })
                    .build())
            }
        } catch (_: SecurityException) { }
    }

    fun hot(ctx: Context, list: List<Opportunity>) {
        if (list.isEmpty() || !allowed(ctx)) return
        channels(ctx)
        val top = list.first()
        val lines = list.take(5).map { "${it.grade} • ${it.item.title.take(40)} — profit ${Money.format(it.profit)}" }
        try {
            NotificationManagerCompat.from(ctx).notify(790_001, NotificationCompat.Builder(ctx, CH_HOT).setSmallIcon(R.drawable.ic_stat_tag)
                .setContentTitle("🔥 ${list.size} naye hot products (zero investment)")
                .setContentText(lines.first())
                .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
                .setAutoCancel(true)
                .setContentIntent(pi(ctx, 790_001) { putExtra(EXTRA_ITEM, top.item.id) })
                .build())
        } catch (_: SecurityException) { }
    }
}

/** Background: sync supplier database, refresh trends, alert on my listings + hot products. */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MarketApp
        return try {
            app.repo.syncAll()
            runCatching { app.repo.refreshTrends() }
            runCatching { app.repo.pruneOld() }
            val prefs = app.getSharedPreferences("m360_worker", Context.MODE_PRIVATE)
            val seen = prefs.getStringSet("hot_seen", emptySet()).orEmpty()
            val hot = app.repo.opportunities(limit = 30).filter { it.score >= 75 && it.zeroRisk && it.item.id.toString() !in seen }
            Notifier.hot(app, hot)
            prefs.edit().putStringSet("hot_seen", (seen + hot.map { it.item.id.toString() }).toList().takeLast(500).toSet()).apply()
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun schedule(ctx: Context, hours: Int, replace: Boolean) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(hours.coerceIn(1, 48).toLong(), TimeUnit.HOURS).setConstraints(net).setInitialDelay(30, TimeUnit.MINUTES).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("m360_sync", if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req)
        }
        fun runNow(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniqueWork("m360_sync_now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(net).build())
    }
}
