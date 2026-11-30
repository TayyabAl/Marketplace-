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
    val shown = listings.filter { filter.isBlank() || it.status == filter }
    val avgReady = if (listings.isEmpty()) 0 else listings.map { Readiness.score(Readiness.check(it, s)) }.average().toInt()

    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().background(Navy).statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(2) }) {
            Hero {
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
                    Stat("${listings.size}", "products", Modifier.weight(1f))
                    Stat("${listings.count { it.status == ListingStatus.LIVE }}", "live", Modifier.weight(1f), Green)
                    Stat("$avgReady", "avg readiness", Modifier.weight(1f), scoreColor(avgReady))
                }
                Gap(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton(if (busy) "Ban raha…" else "Store WhatsApp par", Modifier.weight(1f), Icons.Outlined.Share, enabled = !busy && listings.isNotEmpty()) {
                        busy = true
                        scope.launch {
                            val live = listings.filter { it.status != ListingStatus.SOLD_OUT }.take(6)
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
            Empty("Store khali hai", "Hunt se product chunein → Price Lab → \"Mini Store mein lagao\". Photos, title, description sab khud ban jayega.", Icons.Outlined.Storefront) {
                GoldButton("Product hunt karo", icon = Icons.Outlined.TravelExplore) { nav.tab(Routes.HUNT) }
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
private fun ListingTile(l: Listing, s: AppSettings, onClick: () -> Unit) {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListingScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val l0 by remember { app.repo.listing(id) }.collectAsState(initial = null)
    var edit by remember { mutableStateOf(false) }
    var mpStep by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id) { app.repo.refreshListingMarket(id) }
    val l = l0
    Page(l?.code ?: "Product", l?.supplierName?.let { "Supplier: $it" }, onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { edit = !edit }) { Icon(if (edit) Icons.Outlined.Close else Icons.Outlined.Edit, null, tint = Gold) } }) { pad ->
        if (l == null) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = Gold) }; return@Page }
        val checks = Readiness.check(l, s)
        val ready = Readiness.score(checks)
        val profit = profitOf(l, s)
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // gallery
            val imgs = l.imageList
            if (imgs.isNotEmpty()) {
                val pager = rememberPagerState { imgs.size }
                Box(Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(24.dp)).background(Color.White)) {
                    HorizontalPager(pager) { i -> AsyncImage(imgs[i], null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(12.dp)) }
                    Box(Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(10.dp)).background(Navy.copy(alpha = 0.7f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("${pager.currentPage + 1}/${imgs.size}", color = Ink, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Text(l.title, color = Ink, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(money(l.price), color = Gold2, style = MaterialTheme.typography.headlineSmall)
                l.oldPrice?.let { if (l.price != null && it > l.price) { WGap(8.dp); Text("market ${money(it)}", color = Muted, textDecoration = TextDecoration.LineThrough, style = MaterialTheme.typography.bodySmall) } }
                Spacer(Modifier.weight(1f))
                Tag(ListingStatus.label(l.status), if (l.status == ListingStatus.LIVE) Green else Gold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                profit?.let { Tag("Profit ${money(it)}", if (it >= s.minProfit) Green else Amber) }
                l.marketLow?.let { Tag("Sab se sasta: ${money(it)} (${l.marketStore})", if (l.price != null && l.price <= it) Green else Red) }
            }

            if (edit) ListingEditor(l) { edit = false }

            // ---- readiness ----
            Glass(highlight = ready >= 80) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ScoreRing(ready, 70.dp, "/100")
                    WGap(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Sale readiness", color = Ink, style = MaterialTheme.typography.titleMedium)
                        Text(when { ready >= 85 -> "Bohat mazboot listing — pehli post par sale ka behtareen mauqa"; ready >= 65 -> "Achi hai — neeche wali cheezein theek karein"; else -> "Abhi kamzor — ye theek karein" },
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
                Text("Ye score koi guarantee nahi — ye un cheezon ka checklist hai jo Marketplace par jaldi bikne wali listings mein hoti hain.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }

            // ---- create ----
            Section("Studio")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton("Poster + Video", Modifier.weight(1f), Icons.Outlined.Movie) { nav.navigate(Routes.studio(l.id)) }
                GhostButton("Text dobara likho", Modifier.weight(1f), Icons.Outlined.AutoAwesome) {
                    scope.launch { app.repo.saveListing(l.copy(title = CopyWriter.title(l.title, l.brand), description = CopyWriter.description(l, s))); ctx.toast("Title + description update") }
                }
            }

            // ---- post: WhatsApp ----
            Section("WhatsApp")
            Glass {
                Text("Status par video (ya poster) aur customers / groups ko photos + text.", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(8.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton("Status", Modifier.weight(1f), Icons.Outlined.Bolt) {
                        val f = listOf(l.videoFile, l.posterFile).firstOrNull { it.isNotBlank() && File(it).exists() }
                        if (f == null) { ctx.toast("Pehle Studio mein poster / video banayein"); nav.navigate(Routes.studio(l.id)); return@GoldButton }
                        Share.files(app, ctx, listOf(File(f)), if (f.endsWith(".mp4")) "video/mp4" else "image/jpeg", Share.wa(ctx), CopyWriter.caption(l, s))
                        scope.launch { app.repo.markPosted(l.id, true) }
                    }
                    GhostButton("Photos + text", Modifier.weight(1f), Icons.Outlined.Send) {
                        busy = "Photos…"
                        scope.launch {
                            val files = withContext(Dispatchers.IO) { l.imageList.take(5).mapNotNull { app.images.localFile(it) }.mapIndexed { i, f -> f.copyTo(File(app.images.outDir, "${l.code}_$i.jpg"), true) } }
                            busy = null
                            Share.files(app, ctx, files, "image/*", Share.wa(ctx), l.description.ifBlank { CopyWriter.caption(l, s) })
                            app.repo.markPosted(l.id, true)
                        }
                    }
                }
            }

            // ---- post: Marketplace assistant ----
            Section("Facebook Marketplace")
            Glass(highlight = mpStep in 1..5) {
                Text("5 qadam — har qadam ek tap. App photos gallery mein rakhta hai aur har cheez copy karta hai, aap Marketplace form mein paste karein.", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(8.dp)
                val steps = listOf("1. Photos gallery mein (1080×1080)", "2. Title copy", "3. Price copy", "4. Description copy", "5. Marketplace kholo")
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
                        Icon(if (done) Icons.Outlined.CheckCircle else Icons.Outlined.ChevronRight, null, tint = if (done) Green else Gold)
                        WGap(8.dp)
                        Text(st, color = Ink, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Gap(6.dp)
                GoldButton("Post ho gaya ✓", Modifier.fillMaxWidth()) { scope.launch { app.repo.markPosted(l.id, false); ctx.toast("Marketplace post record ho gaya") } }
                Text("Tip: har 7 din baad \"Renew\" / dobara post karein — listing upar aati hai.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
            }

            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }

            // ---- chat replies ----
            Section("Customer replies (copy)")
            Glass(padding = 10.dp) {
                CopyWriter.quickReplies(l, s).forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().clickable { ctx.copy(k, v) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ContentCopy, null, tint = Gold, modifier = Modifier.size(16.dp)); WGap(8.dp)
                        Column { Text(k, color = Ink, style = MaterialTheme.typography.labelLarge); Text(v, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }

            // ---- order / supplier ----
            Section("Order aaya?")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton("Order likho", Modifier.weight(1f), Icons.Outlined.ReceiptLong) { nav.navigate(Routes.order(0, l.id)) }
                GhostButton("Supplier page", Modifier.weight(1f), Icons.Outlined.OpenInNew, enabled = l.supplierUrl.isNotBlank()) { ctx.openUrl(l.supplierUrl) }
            }
            if (l.supplierItemId != null) GhostButton("Price Lab / comparison", Modifier.fillMaxWidth(), Icons.Outlined.Calculate) { nav.navigate(Routes.opportunity(l.supplierItemId)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ListingStatus.all.forEach { st ->
                    val sel = l.status == st
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (sel) Gold.copy(alpha = 0.2f) else Card).clickable { scope.launch { app.repo.saveListing(l.copy(status = st)) } }.padding(8.dp),
                        contentAlignment = Alignment.Center) { Text(ListingStatus.label(st), color = if (sel) Gold2 else Muted, style = MaterialTheme.typography.labelSmall) }
                }
            }
            TextButton(onClick = { scope.launch { app.repo.deleteListing(l); nav.popBackStack() } }) { Text("Delete product", color = Red) }
        }
    }
}

/** Square 1080 copies of every photo + the poster into Pictures/Marketplace360/<code>. */
private suspend fun marketplacePhotos(app: MarketApp, l: Listing): Int = withContext(Dispatchers.IO) {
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

@Composable
private fun ListingEditor(l: Listing, done: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var title by remember(l.id) { mutableStateOf(l.title) }
    var price by remember(l.id) { mutableStateOf(Money.toEditText(l.price)) }
    var old by remember(l.id) { mutableStateOf(Money.toEditText(l.oldPrice)) }
    var cost by remember(l.id) { mutableStateOf(Money.toEditText(l.cost)) }
    var features by remember(l.id) { mutableStateOf(l.features) }
    var desc by remember(l.id) { mutableStateOf(l.description) }
    var images by remember(l.id) { mutableStateOf(l.imageList) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris: List<Uri> ->
        scope.launch { val refs = withContext(Dispatchers.IO) { uris.mapNotNull { app.images.importPicked(it) } }; images = images + refs }
    }
    Glass(highlight = true) {
        Text("Edit", color = Gold2, style = MaterialTheme.typography.titleSmall)
        Gap(6.dp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(title, { title = it }, "Title (${title.length}/80)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(price, { price = it }, "Price", Modifier.weight(1f))
                MoneyField(cost, { cost = it }, "Cost", Modifier.weight(1f))
            }
            MoneyField(old, { old = it }, "Market price (kati hui, optional)")
            Field(features, { features = it }, "Features (har line ek)", singleLine = false, minLines = 3)
            Field(desc, { desc = it }, "Description", singleLine = false, minLines = 5)
            Text("Photos (${images.size})", color = Muted, style = MaterialTheme.typography.labelMedium)
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                images.forEach { ref ->
                    Box {
                        Thumb(ref, 64.dp)
                        Box(Modifier.align(Alignment.TopEnd).size(20.dp).clip(CircleShape).background(Red).clickable { images = images - ref }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Card2).clickable {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.AddPhotoAlternate, null, tint = Gold) }
            }
            GoldButton("Save", Modifier.fillMaxWidth()) {
                scope.launch {
                    app.repo.saveListing(l.copy(title = title.trim(), price = parseMoney(price), oldPrice = parseMoney(old), cost = parseMoney(cost),
                        features = features.trim(), description = desc.trim(), images = images.joinToString("\n")))
                    done()
                }
            }
        }
    }
}
