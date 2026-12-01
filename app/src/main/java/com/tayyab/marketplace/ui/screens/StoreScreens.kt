package com.tayyab.marketplace.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.AppSettings
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.data.ListingStatus
import com.tayyab.marketplace.engine.CopyWriter
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.engine.Readiness
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object Share {
    const val WA = "com.whatsapp"; const val WA_B = "com.whatsapp.w4b"; const val FB = "com.facebook.katana"; const val CANVA = "com.canva.editor"
    fun installed(ctx: Context, pkg: String) = ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    /** WhatsApp Business first (setting), normal WhatsApp as fallback. */
    fun wa(ctx: Context): String? {
        val business = (ctx.applicationContext as? MarketApp)?.settings?.current?.waBusiness ?: true
        val order = if (business) listOf(WA_B, WA) else listOf(WA, WA_B)
        return order.firstOrNull { installed(ctx, it) }
    }

    fun files(app: MarketApp, ctx: Context, files: List<File>, mime: String, pkg: String?, text: String?) {
        if (files.isEmpty()) { ctx.toast("Pehle file banayein"); return }
        val uris = ArrayList(files.map { app.images.shareUri(it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        i.type = mime
        if (!text.isNullOrBlank()) i.putExtra(Intent.EXTRA_TEXT, text)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (pkg != null && installed(ctx, pkg)) ctx.startActivity(Intent(i).setPackage(pkg))
            else ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

fun profitOf(l: Listing, s: AppSettings): Long? = if (l.price != null && l.cost != null) Pricing.profitAt(l.price, CostModel.of(l.cost, s)) else null

/** 1080×1350 store card with up to 6 products (for WhatsApp). */
fun storeCard(app: MarketApp, list: List<Listing>, s: AppSettings): File? {
    if (list.isEmpty()) return null
    val w = 1080; val h = 1350
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    c.drawColor(0xFF070B1A.toInt())
    val gold = 0xFFE9B949.toInt()
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 56f; isFakeBoldText = true }
    c.drawText(s.businessName, 60f, 110f, tp)
    tp.textSize = 32f; tp.isFakeBoldText = false; tp.color = gold
    c.drawText("Aaj ki deals • ${s.deliveryText}".take(52), 60f, 160f, tp)
    val cols = 2; val cellW = (w - 60 * 2 - 30) / cols; val cellH = 340
    list.take(6).forEachIndexed { i, l ->
        val x = 60f + (i % cols) * (cellW + 30); val y = 200f + (i / cols) * (cellH + 20)
        val r = RectF(x, y, x + cellW, y + cellH)
        c.drawRoundRect(r, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF131A3A.toInt() })
        val img = l.mainImage?.let { app.images.load(it, 400) }
        if (img != null) {
            val box = RectF(x + 16, y + 16, x + cellW - 16, y + 220)
            c.drawRoundRect(box, 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() })
            val sc = minOf((box.width() - 20) / img.width, (box.height() - 20) / img.height)
            val iw = img.width * sc; val ih = img.height * sc
            c.drawBitmap(img, null, RectF(box.centerX() - iw / 2, box.centerY() - ih / 2, box.centerX() + iw / 2, box.centerY() + ih / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF4F6FF.toInt(); textSize = 26f }
        val title = l.title.let { if (t.measureText(it) > cellW - 32) it.take(28) + "…" else it }
        c.drawText(title, x + 16, y + 262, t)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; textSize = 38f; isFakeBoldText = true }
        c.drawText(Money.format(l.price), x + 16, y + 312, p)
    }
    val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold; textSize = 40f; isFakeBoldText = true }
    val cta = if (s.phone.isNotBlank()) "Order: WhatsApp ${s.phone}" else "Order ke liye message karein"
    c.drawText(cta, (w - f.measureText(cta)) / 2, h - 50f, f)
    return app.images.saveJpeg(bmp, "store_card_${System.currentTimeMillis()}").also { bmp.recycle() }
}

/** Square 1080 copies of every photo + the poster into Pictures/Marketplace360/<code>. */
internal suspend fun marketplacePhotos(app: MarketApp, l: Listing): Int = withContext(Dispatchers.IO) {
    var n = 0
    if (l.posterFile.isNotBlank() && File(l.posterFile).exists()) { if (app.images.toGallery(File(l.posterFile), "Marketplace360/${l.code}") != null) n++ }
    l.imageList.take(9).forEachIndexed { i, ref ->
        runCatching {
            val b = app.images.load(ref, 1080) ?: return@runCatching
            val sq = app.images.square(b)
            val f = app.images.saveJpeg(sq, "${l.code}_mp_$i")
            if (app.images.toGallery(f, "Marketplace360/${l.code}") != null) n++
        }
    }
    n
}
