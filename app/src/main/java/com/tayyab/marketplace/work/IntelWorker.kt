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
import com.tayyab.marketplace.intel.EventKind
import com.tayyab.marketplace.intel.SyncReport
import com.tayyab.marketplace.intel.WatchedChange
import java.util.concurrent.TimeUnit

/** Notifications for competitor changes. Tapping opens the item; "Poster update" opens Poster Studio. */
object IntelNotifier {
    const val CHANNEL = "rival_changes"
    const val CHANNEL_WATCH = "rival_watched"
    const val EXTRA_RIVAL_PRODUCT = "rivalProductId"
    const val EXTRA_POSTER_PRODUCT = "posterProductId"
    const val EXTRA_POSTER_RIVAL = "posterRivalProductId"
    const val EXTRA_OPEN_INTEL = "openIntel"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Competitor summary", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Japan Electronics, Umar, Bismillah… ki price/new product summary"
            })
        }
        if (nm.getNotificationChannel(CHANNEL_WATCH) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_WATCH, "Watched product price change", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Jin products ko aap watch karte hain un ki price badalne par foran alert"
            })
        }
    }

    private fun allowed(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun pi(context: Context, code: Int, fill: Intent.() -> Unit): PendingIntent {
        val i = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            fill()
        }
        return PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun report(context: Context, reports: List<SyncReport>) {
        if (!allowed(context)) return
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        try {
            reports.flatMap { it.watched }.take(10).forEach { watched(context, nm, it) }
            val changed = reports.filter { it.ok && it.changes > 0 }
            if (changed.isNotEmpty()) {
                val lines = changed.map { "${it.rival.name}: ${it.summary()}" }
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_tag)
                    .setContentTitle("Competitors mein ${changed.sumOf { it.changes }} tabdeeliyan")
                    .setContentText(lines.first())
                    .setStyle(NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } })
                    .setAutoCancel(true)
                    .setContentIntent(pi(context, 700001) { putExtra(EXTRA_OPEN_INTEL, true) })
                    .build()
                nm.notify(700001, n)
            }
        } catch (e: SecurityException) { /* permission revoked */ }
    }

    private fun watched(context: Context, nm: NotificationManagerCompat, c: WatchedChange) {
        val id = 710000 + (c.item.id % 80000).toInt()
        val title = when (c.kind) {
            EventKind.DROP -> "⬇ ${c.rival.name} ne price kam ki"
            EventKind.RISE -> "⬆ ${c.rival.name} ne price barhai"
            EventKind.OUT -> "${c.rival.name}: stock khatam"
            EventKind.BACK -> "${c.rival.name}: stock wapas"
            EventKind.SALE -> "${c.rival.name}: sale shuru"
            else -> "${c.rival.name}: ${EventKind.label(c.kind)}"
        }
        val sb = StringBuilder(c.item.title)
        if (c.oldPrice != null && c.newPrice != null && c.oldPrice != c.newPrice) sb.append("\n${Money.format(c.oldPrice)} → ${Money.format(c.newPrice)}")
        c.suggestion?.let { s ->
            if (s.suggested != null) {
                sb.append("\nAap ki price: ${Money.format(s.myPrice)} → naya mashwara ${Money.format(s.suggested)}")
                s.profitAtSuggested?.let { sb.append(" (profit ${Money.format(it)})") }
            }
        }
        val b = NotificationCompat.Builder(context, CHANNEL_WATCH)
            .setSmallIcon(R.drawable.ic_stat_tag)
            .setContentTitle(title)
            .setContentText(sb.lineSequence().drop(1).firstOrNull() ?: c.item.title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(sb.toString()))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi(context, id) { putExtra(EXTRA_RIVAL_PRODUCT, c.item.id) })
            .addAction(0, "Poster update", pi(context, id + 1) {
                val pid = c.item.myProductId
                if (pid != null) putExtra(EXTRA_POSTER_PRODUCT, pid) else putExtra(EXTRA_POSTER_RIVAL, c.item.id)
            })
        nm.notify(id, b.build())
    }
}

class IntelWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as MarketApp
        return try {
            val reports = app.intel.syncAll()
            runCatching { app.intel.prune() }
            IntelNotifier.report(app, reports)
            Result.success()
        } catch (e: Exception) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val PERIODIC = "market_rival_sync"
        private const val NOW = "market_rival_sync_now"
        private val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context, hours: Int, replace: Boolean) {
            val h = hours.coerceIn(1, 48).toLong()
            val req = PeriodicWorkRequestBuilder<IntelWorker>(h, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInitialDelay(20, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC, if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req
            )
        }

        fun runNow(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<IntelWorker>().setConstraints(constraints).build()
            )
        }
    }
}
