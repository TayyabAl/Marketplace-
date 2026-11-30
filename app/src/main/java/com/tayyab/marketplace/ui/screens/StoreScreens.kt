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
    fun wa(ctx: Context) = if (installed(ctx, WA)) WA else if (installed(ctx, WA_B)) WA_B else null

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

// =====================================================================
// MINI STORE
// =====================================================================

@Composable
fun StoreScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var newDialog by remember { mutableStateOf(false) }
    val market = listings.filter { it.stage >= 4 }
    val shown = market.filter { filter.isBlank() || it.status == filter }
    val avgReady = if (market.isEmpty()) 0 else market.map { Readiness.score(Readiness.check(it, s)) }.average().toInt()

    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().background(Navy).statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(2) }) {
            Hero {
                Text("STEP 4 • MARKET — MERA STORE", color = Gold2, style = MaterialTheme.typography.labelSmall)
                Gap(8.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(GoldBrush), contentAlignment = Alignment.Center) {
                        Text(s.businessName.take(1).uppercase(), color = Color(0xFF1A1200), style = MaterialTheme.typography.headlineSmall)
                    }
                    WGap(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(s.businessName, color = Ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${s.city} • ${s.deliveryText}", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Gap(12.dp)
                Row {
                    Stat("${market.size}", "ready", Modifier.weight(1f))
                    Stat("${market.count { it.status == ListingStatus.LIVE }}", "live", Modifier.weight(1f), Green)
                    Stat("$avgReady", "avg readiness", Modifier.weight(1f), scoreColor(avgReady))
                }
                Gap(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton(if (busy) "Ban raha…" else "Store WhatsApp par", Modifier.weight(1f), Icons.Outlined.Share, enabled = !busy && market.isNotEmpty()) {
                        busy = true
                        scope.launch {
                            val live = market.filter { it.status != ListingStatus.SOLD_OUT }.take(6)
                            val f = withContext(Dispatchers.Default) { storeCard(app, live, s) }
                            val text = buildString {
                                appendLine("🛍 ${s.businessName} — aaj ki deals"); appendLine()
                                live.forEach { appendLine("• ${it.title} — ${Money.format(it.price)}") }
                                appendLine(); appendLine("🚚 ${s.deliveryText}"); if (s.phone.isNotBlank()) append("📞 ${s.phone}")
                            }
                            Share.files(app, ctx, listOfNotNull(f), "image/jpeg", Share.wa(ctx), text)
                            busy = false
                        }
                    }
                    GhostButton("Naya", icon = Icons.Outlined.Add) { newDialog = true }
                }
            }
        }
        item(span = { GridItemSpan(2) }) {
            ChipRow(listOf("" to "Sab", ListingStatus.LIVE to "Live", ListingStatus.DRAFT to "Draft", ListingStatus.PAUSED to "Paused", ListingStatus.SOLD_OUT to "Sold out"), filter) { filter = it }
        }
        if (shown.isEmpty()) item(span = { GridItemSpan(2) }) {
            Empty("Abhi koi product ready nahi", "Step 1 mein product chunein → Step 2 details → Step 3 images. Phir product yahan aa kar post hoga.", Icons.Outlined.Storefront) {
                GoldButton("Step 1: Product hunt", icon = Icons.Outlined.TravelExplore) { nav.tab(Routes.HUNT) }
            }
        }
        items(shown, key = { it.id }) { l -> ListingTile(l, s) { nav.navigate(Routes.listing(l.id)) } }
    }
    if (newDialog) {
        var title by remember { mutableStateOf("") }
        var price by remember { mutableStateOf("") }
        var cost by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newDialog = false }, containerColor = Card, title = { Text("Naya product (manual)", color = Ink) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Field(title, { title = it }, "Title"); MoneyField(cost, { cost = it }, "Cost"); MoneyField(price, { price = it }, "Selling price") } },
            confirmButton = { TextButton(onClick = {
                if (title.isNotBlank()) scope.launch { val id = app.repo.newListing(title.trim(), parseMoney(price), parseMoney(cost)); newDialog = false; nav.navigate(Routes.listing(id)) }
            }) { Text("Banao", color = Gold) } },
            dismissButton = { TextButton(onClick = { newDialog = false }) { Text("Cancel", color = Muted) } })
    }
}

@Composable
fun ListingTile(l: Listing, s: AppSettings, onClick: () -> Unit) {
    val ready = Readiness.score(Readiness.check(l, s))
    Column(Modifier.clip(RoundedCornerShape(22.dp)).background(Card).clickable(onClick = onClick)) {
        Box {
            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.White)) {
                if (l.mainImage != null) AsyncImage(l.mainImage, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
            }
            Box(Modifier.align(Alignment.TopStart).padding(8.dp)) {
                Tag(ListingStatus.label(l.status), when (l.status) { ListingStatus.LIVE -> Green; ListingStatus.DRAFT -> Gold; else -> Muted })
            }
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(Navy.copy(alpha = 0.85f))) { ScoreRing(ready, 40.dp) }
        }
        Column(Modifier.padding(10.dp)) {
            Text(l.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(34.dp))
            Text(money(l.price), color = Gold2, style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Tag("WA", if (l.waPostedAt != null) Green else Muted)
                Tag("FB", if (l.fbPostedAt != null) Green else Muted)
                profitOf(l, s)?.let { Tag("+${money(it)}", if (it > 0) Green else Red) }
            }
        }
    }
}

/** 1080×1350 store card with up to 6 products (for WhatsApp). */
private fun storeCard(app: MarketApp, list: List<Listing>, s: AppSettings): File? {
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

// =====================================================================
// LISTING — sell it
// =====================================================================

/** Step 4 — readiness check + WhatsApp + Facebook Marketplace posting. */
@Composable
fun SellContent(l: Listing, nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var mpStep by remember(l.id) { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    val checks = Readiness.check(l, s)
    val ready = Readiness.score(checks)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // ---- readiness ----
        Glass(highlight = ready >= 80) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreRing(ready, 70.dp, "/100")
                WGap(12.dp)
                Column(Modifier.weight(1f)) {
                    Text("Sale readiness", color = Ink, style = MaterialTheme.typography.titleMedium)
                    Text(when { ready >= 85 -> "Bohat mazboot listing — post kar dein"; ready >= 65 -> "Achi hai — neeche wali cheezein theek karein"; else -> "Abhi kamzor — pichle steps mein ye theek karein" },
                        color = Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Gap(8.dp)
            checks.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Icon(if (c.ok) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, null, tint = if (c.ok) Green else Muted, modifier = Modifier.size(18.dp))
                    WGap(8.dp)
                    Column(Modifier.weight(1f)) {
                        Text(c.label, color = if (c.ok) Ink else Muted, style = MaterialTheme.typography.bodySmall)
                        if (!c.ok) Text(c.hint, color = Amber, style = MaterialTheme.typography.labelSmall)
                    }
                    Text("+${c.points}", color = if (c.ok) Green else Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
            Gap(6.dp)
            Text("Ye score guarantee nahi — un cheezon ka checklist hai jo jaldi bikne wali listings mein hoti hain.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }

        // ---- Marketplace assistant ----
        Section("Facebook Marketplace")
        Glass(highlight = mpStep in 1..5) {
            Text("Har qadam ek tap — app photos gallery mein rakhta hai aur har cheez copy karta hai, aap Marketplace form mein paste karein.", color = Muted, style = MaterialTheme.typography.labelSmall)
            Gap(8.dp)
            val steps = listOf("Photos gallery mein (1080×1080)", "Title copy", "Price copy", "Description copy", "Marketplace kholo")
            steps.forEachIndexed { i, st ->
                val done = mpStep > i
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (done) Green.copy(alpha = 0.10f) else Color.Transparent).clickable {
                    when (i) {
                        0 -> { busy = "Photos tayyar…"; scope.launch { val n = marketplacePhotos(app, l); busy = null; ctx.toast("$n photos → Pictures/Marketplace360/${l.code}"); mpStep = maxOf(mpStep, 1) } }
                        1 -> { ctx.copy("Title", l.title); mpStep = maxOf(mpStep, 2) }
                        2 -> { ctx.copy("Price", ((l.price ?: 0) / 100).toString()); mpStep = maxOf(mpStep, 3) }
                        3 -> { ctx.copy("Description", l.description.ifBlank { CopyWriter.description(l, s) }); mpStep = maxOf(mpStep, 4) }
                        else -> { ctx.openUrl("https://www.facebook.com/marketplace/create/item"); mpStep = 5 }
                    }
                }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(if (done) Green else Gold.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        if (done) Icon(Icons.Outlined.Check, null, tint = Navy, modifier = Modifier.size(16.dp)) else Text("${i + 1}", color = Gold, style = MaterialTheme.typography.labelMedium)
                    }
                    WGap(10.dp)
                    Text(st, color = Ink, style = MaterialTheme.typography.bodyMedium)
                }
            }
            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }
            Gap(6.dp)
            GoldButton("Marketplace par post ho gaya ✓", Modifier.fillMaxWidth()) { scope.launch { app.repo.markPosted(l.id, false); ctx.toast("Record ho gaya — Live") } }
            Text("Tip: har 7 din baad dobara post / renew karein — listing upar aati hai.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
        }

        // ---- WhatsApp ----
        Section("WhatsApp")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoldButton("Status", Modifier.weight(1f), Icons.Outlined.Bolt) {
                val f = listOf(l.videoFile, l.posterFile).firstOrNull { it.isNotBlank() && File(it).exists() }
                if (f == null) { ctx.toast("Pehle Step 3 mein poster / video banayein"); return@GoldButton }
                Share.files(app, ctx, listOf(File(f)), if (f.endsWith(".mp4")) "video/mp4" else "image/jpeg", Share.wa(ctx), CopyWriter.caption(l, s))
                scope.launch { app.repo.markPosted(l.id, true) }
            }
            GhostButton("Photos + text", Modifier.weight(1f), Icons.Outlined.Send) {
                scope.launch {
                    val files = withContext(Dispatchers.IO) { l.imageList.take(5).mapNotNull { app.images.localFile(it) }.mapIndexed { i, f -> f.copyTo(File(app.images.outDir, "${l.code}_$i.jpg"), true) } }
                    Share.files(app, ctx, files, "image/*", Share.wa(ctx), l.description.ifBlank { CopyWriter.caption(l, s) })
                    app.repo.markPosted(l.id, true)
                }
            }
        }

        // ---- chat replies ----
        Section("Customer ko jawab (tap = copy)")
        Glass(padding = 10.dp) {
            CopyWriter.quickReplies(l, s).forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().clickable { ctx.copy(k, v) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.ContentCopy, null, tint = Gold, modifier = Modifier.size(16.dp)); WGap(8.dp)
                    Column { Text(k, color = Ink, style = MaterialTheme.typography.labelLarge); Text(v, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }

        // ---- order ----
        Section("Order aaya?")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GoldButton("Order likho", Modifier.weight(1f), Icons.Outlined.ReceiptLong) { nav.navigate(Routes.order(0, l.id)) }
            GhostButton("Supplier page", Modifier.weight(1f), Icons.Outlined.OpenInNew, enabled = l.supplierUrl.isNotBlank()) { ctx.openUrl(l.supplierUrl) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ListingStatus.all.forEach { st ->
                val sel = l.status == st
                Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (sel) Gold.copy(alpha = 0.2f) else Card).clickable { scope.launch { app.repo.saveListing(l.copy(status = st)) } }.padding(8.dp),
                    contentAlignment = Alignment.Center) { Text(ListingStatus.label(st), color = if (sel) Gold2 else Muted, style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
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
