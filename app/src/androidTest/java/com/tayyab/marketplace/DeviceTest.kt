package com.tayyab.marketplace

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tayyab.marketplace.media.PosterFormat
import com.tayyab.marketplace.media.PosterSpec
import com.tayyab.marketplace.media.VideoSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DeviceTest {
    private val app get() = ApplicationProvider.getApplicationContext<MarketApp>()
    private fun product() = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    @Test fun posterRendersAllFormats() {
        PosterFormat.all.forEach { f ->
            val b = app.posters.render(PosterSpec(format = f, title = "Westpoint Room Heater WF-5254", price = 1_499_900, oldPrice = 1_799_900,
                badge = "Mega Sale", bullets = listOf("2000W", "Cash on Delivery"), business = "Test Store", phone = "0300", footer = "Islamabad"), product())
            val (w, h) = PosterFormat.size(f)
            assertEquals(w, b.width); assertEquals(h, b.height)
        }
    }

    @Test fun videoEncodesMp4() {
        val out = File(app.cacheDir, "test_ad.mp4")
        val spec = VideoSpec("midnight_gold", "Westpoint Room Heater", "Westpoint", 1_499_900, 1_799_900, "Sale", listOf("2000W"), "Test", "0300", "Islamabad")
        val t0 = System.currentTimeMillis()
        app.video.make(spec, product(), out, seconds = 2f)
        Log.i("M360_TEST", "video 2s took ${System.currentTimeMillis() - t0} ms, size ${out.length()}")
        assertTrue(out.length() > 5_000)
    }

    @Test fun databaseAndDefaults() = runBlocking {
        app.repo.ensureDefaults()
        assertTrue(app.db.stores().all().size >= 3)
        val id = app.repo.newListing("Test heater", 1_500_000, 1_100_000)
        assertTrue(id > 0)
    }
}
