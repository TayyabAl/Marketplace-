package com.tayyab.marketplace

import android.app.Application
import com.tayyab.marketplace.core.net.ExtractedProduct
import com.tayyab.marketplace.data.Repository
import com.tayyab.marketplace.data.MarketDb
import com.tayyab.marketplace.data.SettingsStore
import com.tayyab.marketplace.media.CatalogueBuilder
import com.tayyab.marketplace.media.ImageTools
import com.tayyab.marketplace.work.Notifier
import com.tayyab.marketplace.work.PriceWatchWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MarketApp : Application() {
    lateinit var db: MarketDb private set
    lateinit var settings: SettingsStore private set
    lateinit var repo: Repository private set
    lateinit var images: ImageTools private set
    lateinit var catalogue: CatalogueBuilder private set
    lateinit var scenes: com.tayyab.marketplace.media.SceneRenderer private set
    lateinit var intel: com.tayyab.marketplace.intel.IntelRepository private set
    lateinit var posters: com.tayyab.marketplace.media.PosterRenderer private set

    /** Poster Studio hand-off (from notification, catalogue, product). */
    @Volatile var posterSeed: com.tayyab.marketplace.ui.screens.PosterSeed? = null

    /** Hand-off between the browser / deal list and the "new product" review screen. */
    @Volatile var pendingDraft: ExtractedProduct? = null

    /** Images to show in the full-screen viewer (product images when pid > 0, gallery files otherwise). */
    @Volatile var viewerRefs: List<String> = emptyList()
    @Volatile var viewerIndex: Int = 0
    @Volatile var viewerPid: Long = 0

    /** Which Sales sub-tab to open next (e.g. Leads from a follow-up notification). */
    @Volatile var pendingSalesTab: Int? = null

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        db = MarketDb.build(this)
        settings = SettingsStore(this)
        repo = Repository(db, settings, { alert -> Notifier.notify(this, alert) }, { lead -> com.tayyab.marketplace.work.LeadNotifier.notify(this, lead) })
        images = ImageTools(this)
        catalogue = CatalogueBuilder(images)
        scenes = com.tayyab.marketplace.media.SceneRenderer(this)
        intel = com.tayyab.marketplace.intel.IntelRepository(db, repo)
        posters = com.tayyab.marketplace.media.PosterRenderer(this)
        com.tayyab.marketplace.work.IntelNotifier.ensureChannels(this)
        com.tayyab.marketplace.work.IntelWorker.schedule(this, settings.current.rivalHours, replace = false)
        Notifier.ensureChannel(this)
        PriceWatchWorker.schedule(this, settings.current.watchHours, replace = false)
        scope.launch {
            runCatching { intel.ensureDefaultRivals() }
            runCatching { repo.ensureDefaultSites() }
            runCatching { repo.ensureDefaultCategories() }
            runCatching { images.cleanupTemp() }
        }
    }
}
