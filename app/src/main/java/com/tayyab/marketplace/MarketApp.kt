package com.tayyab.marketplace

import android.app.Application
import com.tayyab.marketplace.data.AppDb
import com.tayyab.marketplace.data.Repo
import com.tayyab.marketplace.data.SettingsStore
import com.tayyab.marketplace.media.ImageTools
import com.tayyab.marketplace.media.PosterRenderer
import com.tayyab.marketplace.media.VideoMaker
import com.tayyab.marketplace.work.Notifier
import com.tayyab.marketplace.work.SyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MarketApp : Application() {
    lateinit var db: AppDb private set
    lateinit var settings: SettingsStore private set
    lateinit var repo: Repo private set
    lateinit var images: ImageTools private set
    lateinit var posters: PosterRenderer private set
    lateinit var video: VideoMaker private set

    /** Debug builds only: start a market scan on launch (used by the CI screenshot test). */
    @Volatile var debugAutoScan = false

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        db = AppDb.build(this)
        settings = SettingsStore(this)
        repo = Repo(db, settings) { events -> Notifier.store(this, events) }
        repo.webFallback = { url -> com.tayyab.marketplace.core.net.WebFetcher.text(this, url) }
        images = ImageTools(this)
        posters = PosterRenderer(this)
        video = VideoMaker(this)
        Notifier.channels(this)
        SyncWorker.schedule(this, settings.current.syncHours, replace = false)
        scope.launch { runCatching { repo.ensureDefaults() } }
    }
}
