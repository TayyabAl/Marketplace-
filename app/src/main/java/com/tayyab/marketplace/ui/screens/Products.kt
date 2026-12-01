package com.tayyab.marketplace.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.AppSettings
import com.tayyab.marketplace.data.EventKind
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.data.Platforms
import com.tayyab.marketplace.engine.CopyWriter
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.media.BgRemover
import com.tayyab.marketplace.media.BgResult
import com.tayyab.marketplace.media.PosterFormat
import com.tayyab.marketplace.media.PosterSpec
import com.tayyab.marketplace.media.PosterTemplates
import com.tayyab.marketplace.media.VideoSpec
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Per-platform design file for a product (fixed name, overwritten on regenerate). */
fun designFile(app: MarketApp, l: Listing, format: String) = File(app.images.outDir, "${l.code}_$format.jpg")

private fun nextAction(app: MarketApp, l: Listing): String {
    val hasDesign = PosterFormat.all.any { designFile(app, l, it).exists() } || l.videoFile.isNotBlank()
    val live = Platforms.parse(l.platforms)
    return when { !hasDesign -> "Images banao"; live.isEmpty() -> "Post karo"; else -> "${live.size} jagah live" }
}

// =====================================================================
// MY PRODUCTS
// =====================================================================

@Composable
fun MyProductsScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    val events by remember { app.repo.events(200) }.collectAsState(initial = emptyList())
    var filter by rememberSaveable { mutableStateOf("all") }
    var busy by remember { mutableStateOf(false) }
    val alertIds = events.filter { !it.read && it.listingId != null }.mapNotNull { it.listingId }.toSet()
    val shown = listings.filter { l ->
        val live = Platforms.parse(l.platforms).isNotEmpty()
        when (filter) { "design" -> nextAction(app, l) == "Images banao"; "notlive" -> !live; "live" -> live; "alert" -> l.id in alertIds; else -> true }
    }
    Page("My Products", "${listings.size} products • ${listings.count { Platforms.parse(it.platforms).isNotEmpty() }} live") { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton("Naya product", Modifier.weight(1f), Icons.Outlined.TrendingUp) { nav.tab(Routes.TRENDS) }
                    GhostButton(if (busy) "…" else "Store card", icon = Icons.Outlined.Share, enabled = !busy && listings.isNotEmpty()) {
                        busy = true
                        scope.launch {
                            val list = listings.take(6)
                            val f = withContext(Dispatchers.Default) { storeCard(app, list, s) }
                            val text = buildString { appendLine("🛍 ${s.businessName}"); list.forEach { appendLine("• ${it.title} — ${Money.format(it.price)}") }; if (s.phone.isNotBlank()) append("📞 ${s.phone}") }
                            Share.files(app, ctx, listOfNotNull(f), "image/jpeg", Share.wa(ctx), text)
                            busy = false
                        }
                    }
                }
            }
            item { ChipRow(listOf("all" to "Sab", "alert" to "⚠ Alerts", "design" to "Images baqi", "notlive" to "Live nahi", "live" to "Live"), filter) { filter = it } }
            if (shown.isEmpty()) item {
                Empty(if (listings.isEmpty()) "Abhi koi product nahi" else "Is filter mein kuch nahi", "Trends tab se product kholein → \"Ye product bechna hai\".", Icons.Outlined.Inventory2)
            }
            items(shown, key = { it.id }) { l -> ProductRow(app, l, s, l.id in alertIds) { nav.navigate(Routes.product(l.id)) } }
        }
    }
}

@Composable
private fun ProductRow(app: MarketApp, l: Listing, s: AppSettings, alert: Boolean, onClick: () -> Unit) {
    val live = Platforms.parse(l.platforms)
    val profit = profitOf(l, s)
    Glass(onClick = onClick, padding = 12.dp, highlight = alert) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(l.mainImage, 72.dp)
            WGap(12.dp)
            Column(Modifier.weight(1f)) {
                Text(l.title, color = Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(money(l.price), color = Gold, style = MaterialTheme.typography.titleSmall)
                    if (profit != null) { WGap(8.dp); Text("profit ${money(profit)}", color = if (profit >= s.minProfit) Green else Amber, style = MaterialTheme.typography.labelSmall) }
                }
                if (alert) Text("⚠ Price alert", color = Red, style = MaterialTheme.typography.labelSmall)
            }
        }
        Gap(8.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (live.isEmpty()) Tag("Kahin live nahi", Muted) else live.keys.forEach { Tag(Platforms.label(it), Green) }
            }
            Tag(nextAction(app, l), Gold)
        }
    }
}

// =====================================================================
// ONE PRODUCT
// =====================================================================

@Composable
fun ProductScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val l0 by remember { app.repo.listing(id) }.collectAsState(initial = null)
    val events by remember { app.repo.events(200) }.collectAsState(initial = emptyList())
    LaunchedEffect(id) { app.repo.refreshListingMarket(id) }
    val l = l0
    Page(l?.title ?: "Product", l?.let { "${it.code} • ${it.supplierName}" }, onBack = { nav.popBackStack() }) { pad ->
        if (l == null) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = Gold) }; return@Page }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- header ----
            Glass {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(l.mainImage, 96.dp)
                    WGap(12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(l.title, color = Ink, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(money(l.price), color = Gold, style = MaterialTheme.typography.headlineSmall)
                        Text("≈ \$" + "%.1f".format((l.price ?: 0) / 100.0 / s.usdRate.coerceAtLeast(1)), color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            // ---- alerts for this product ----
            val mine = events.filter { it.listingId == l.id }.take(3)
            if (mine.isNotEmpty()) {
                Glass(highlight = true) {
                    Text("Price alerts", color = Red, style = MaterialTheme.typography.titleSmall)
                    mine.forEach { e -> Text("• ${EventKind.label(e.kind)}: ${e.title}" + if (e.detail.isNotBlank()) "\n  ${e.detail}" else "", color = Ink, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp)) }
                }
            }
            PriceBuilder(l)
            // ---- design ----
            Section("Images & video")
            Glass {
                val made = PosterFormat.all.filter { designFile(app, l, it).exists() }
                if (made.isEmpty() && l.videoFile.isBlank()) Text("Abhi koi design nahi. Har platform (WhatsApp, Marketplace, Instagram, FB ad, Shopify, Etsy) ke hisab se ek tap mein ban jayenge.", color = Muted, style = MaterialTheme.typography.bodySmall)
                else Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    made.forEach { f ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(designFile(app, l, f), null, contentScale = ContentScale.Crop, modifier = Modifier.size(78.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, Line, RoundedCornerShape(12.dp)))
                            Text(PosterFormat.label(f), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    if (l.videoFile.isNotBlank()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(78.dp).clip(RoundedCornerShape(12.dp)).background(DeepBrush), contentAlignment = Alignment.Center) { Icon(Icons.Outlined.PlayCircle, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
                        Text("Video ad", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Gap(10.dp)
                GoldButton(if (PosterFormat.all.any { designFile(app, l, it).exists() }) "Designs badlo / naye banao" else "Sab platforms ki images banao", Modifier.fillMaxWidth(), Icons.Outlined.Palette) { nav.navigate(Routes.studio(l.id)) }
            }
            // ---- go live ----
            Section("Kahan live hai")
            LivePanel(l)
            // ---- text ----
            Section("Title & description")
            TextPanel(l)
            // ---- replies & order ----
            Section("Customer ko jawab (tap = copy)")
            Glass(padding = 10.dp) {
                CopyWriter.quickReplies(l, s).forEach { (k, v) ->
                    Row(Modifier.fillMaxWidth().clickable { ctx.copy(k, v) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.ContentCopy, null, tint = Gold, modifier = Modifier.size(16.dp)); WGap(8.dp)
                        Column { Text(k, color = Ink, style = MaterialTheme.typography.labelLarge); Text(v, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GoldButton("Order aaya", Modifier.weight(1f), Icons.Outlined.ReceiptLong) { nav.navigate(Routes.order(0, l.id)) }
                GhostButton("Supplier page", Modifier.weight(1f), Icons.Outlined.OpenInNew, enabled = l.supplierUrl.isNotBlank()) { ctx.openUrl(l.supplierUrl) }
            }
            l.supplierItemId?.let { GhostButton("Poori market report", Modifier.fillMaxWidth(), Icons.Outlined.QueryStats) { nav.navigate(Routes.trendForItem(it)) } }
            TextButton(onClick = { scope.launch { app.repo.deleteListing(l); nav.popBackStack() } }) { Text("Product hatao", color = Red) }
        }
    }
}

/** Cost + my profit + delivery + COD = customer price. */
@Composable
private fun PriceBuilder(l: Listing) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var costTxt by remember(l.id, l.cost) { mutableStateOf(Money.toEditText(l.cost)) }
    var profitTxt by remember(l.id) { mutableStateOf(Money.toEditText(l.myProfit ?: profitOf(l, s) ?: s.minProfit)) }
    val cost = parseMoney(costTxt)
    val profit = parseMoney(profitTxt) ?: s.minProfit
    Section("Price builder")
    Glass(highlight = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(costTxt, { costTxt = it }, "Supplier cost", Modifier.weight(1f))
            MoneyField(profitTxt, { profitTxt = it }, "Mera profit", Modifier.weight(1f))
        }
        if (cost != null) {
            val cm = CostModel.of(cost, s)
            val final = Pricing.prettyUp(Pricing.priceForProfit(profit, cm), s.roundTo)
            val real = Pricing.profitAt(final, cm)
            KV("Delivery + packing", money(s.deliveryCost + s.packaging))
            KV("COD fee (${s.codFeeBp / 100.0}%) + return risk", money(Pricing.pct(final, s.codFeeBp) + Pricing.returnProvision(cm)))
            HorizontalDivider(color = BrassSoft, modifier = Modifier.padding(vertical = 6.dp))
            KV("Customer price", money(final), Gold, true)
            KV("Asal profit", money(real), if (real >= s.minProfit) Green else Amber, true)
            if (real > 0) KV("\$${s.targetUsd} ke liye", "${Goal.salesNeeded(s.targetPkrPaisa, real)} sales / mahina", Gold2)
            l.marketLow?.let { m ->
                Text(if (final <= m) "✓ ${l.marketStore} (${money(m)}) se sasta" else "⚠ ${l.marketStore} ${money(m)} par hai — aap ${money(final - m)} mehnge",
                    color = if (final <= m) Green else Amber, style = MaterialTheme.typography.labelMedium)
            }
            Gap(8.dp)
            GoldButton(if (final == l.price) "Price lagi hui hai ✓" else "Ye price lagao: ${money(final)}", Modifier.fillMaxWidth(), Icons.Outlined.Check, enabled = final != l.price || cost != l.cost) {
                scope.launch {
                    app.repo.saveDetails(l.copy(cost = cost, price = final))
                    app.repo.setMyPrice(l.id, profit, final)
                    ctx.toast("Price update ✓ — purane posters dobara bana lein")
                }
            }
        }
    }
}

@Composable
private fun TextPanel(l: Listing) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var title by remember(l.id) { mutableStateOf(l.title) }
    var features by remember(l.id) { mutableStateOf(l.features) }
    var desc by remember(l.id) { mutableStateOf(l.description) }
    Glass {
        Field(title, { title = it }, "Title (${title.length}/80)")
        Gap(8.dp)
        Field(features, { features = it }, "Features (har line ek)", singleLine = false, minLines = 3)
        Gap(8.dp)
        Field(desc, { desc = it }, "Description", singleLine = false, minLines = 5)
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton("✨ Khud likho", Modifier.weight(1f)) {
                val c = l.copy(title = title, features = features)
                title = CopyWriter.title(title, l.brand); desc = CopyWriter.description(c.copy(title = title), s)
            }
            GoldButton("Save", Modifier.weight(1f)) {
                scope.launch { app.repo.saveDetails(l.copy(title = title.trim(), features = features.trim(), description = desc.trim())); ctx.toast("Save ✓") }
            }
        }
    }
}

/** Every platform: post helper + live switch. */
@Composable
private fun LivePanel(l: Listing) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val live = Platforms.parse(l.platforms)
    var mp by remember { mutableStateOf(false) }
    fun file(fmt: String) = designFile(app, l, fmt).takeIf { it.exists() }
    Glass(padding = 10.dp) {
        Platforms.all.forEach { p ->
            val on = live.containsKey(p)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (on) Green else Line))
                WGap(10.dp)
                Column(Modifier.weight(1f)) {
                    Text(Platforms.label(p), color = Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text(if (on) "Live ✓ " + (live[p]?.first?.takeIf { it > 0 }?.let { com.tayyab.marketplace.core.Dates.format(it) } ?: "") else "Live nahi", color = if (on) Green else Muted, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = {
                    val cap = CopyWriter.caption(l, s)
                    when (p) {
                        Platforms.WHATSAPP -> {
                            val f = l.videoFile.takeIf { it.isNotBlank() && File(it).exists() }?.let { File(it) } ?: file(PosterFormat.STATUS)
                            if (f == null) ctx.toast("Pehle images banayein") else Share.files(app, ctx, listOf(f), if (f.extension == "mp4") "video/mp4" else "image/jpeg", Share.wa(ctx), cap)
                        }
                        Platforms.MARKETPLACE -> mp = !mp
                        Platforms.INSTAGRAM -> file(PosterFormat.PORTRAIT)?.let { Share.files(app, ctx, listOf(it), "image/jpeg", "com.instagram.android", cap) } ?: ctx.toast("Pehle images banayein")
                        Platforms.FB_PAGE -> file(PosterFormat.FB_AD)?.let { Share.files(app, ctx, listOf(it), "image/jpeg", Share.FB, cap) } ?: ctx.toast("Pehle images banayein")
                        Platforms.DARAZ -> { ctx.copy("Description", l.description); ctx.openUrl("https://sellercenter.daraz.pk") }
                        Platforms.OLX -> { ctx.copy("Description", l.description); ctx.openUrl("https://www.olx.com.pk/post") }
                        Platforms.SHOPIFY -> { file(PosterFormat.SHOPIFY)?.let { runCatching { app.images.toGallery(it, "Marketplace360/${l.code}") } }; ctx.copy("Description", l.description); ctx.openUrl("https://admin.shopify.com") }
                        else -> { file(PosterFormat.ETSY)?.let { runCatching { app.images.toGallery(it, "Marketplace360/${l.code}") } }; ctx.copy("Description", l.description); ctx.openUrl("https://www.etsy.com/your/shops/me/tools/listings/create") }
                    }
                }) { Text("Post", color = Gold) }
                Switch(on, { v -> scope.launch { app.repo.setLive(l.id, p, v) } }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
            }
            if (p == Platforms.MARKETPLACE && mp) MarketplaceSteps(l)
            if (p != Platforms.all.last()) HorizontalDivider(color = Line)
        }
        Text("Post karne ke baad switch on karein — phir app yaad rakhegi ke product kahan live hai.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun MarketplaceSteps(l: Listing) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var done by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).padding(10.dp)) {
        GoldButton("Floating copy button + Marketplace kholo", Modifier.fillMaxWidth(), Icons.Outlined.TouchApp) {
            if (!com.tayyab.marketplace.work.PublishBubbleService.canDraw(ctx)) {
                ctx.toast("\"Display over other apps\" allow karein, phir dobara dabayein")
                ctx.startActivity(com.tayyab.marketplace.work.PublishBubbleService.permissionIntent(ctx))
            } else {
                com.tayyab.marketplace.work.PublishBubbleService.start(ctx, listOf("Title" to l.title, "Price" to ((l.price ?: 0) / 100).toString(),
                    "Description" to l.description.ifBlank { CopyWriter.description(l, s) }, "Category" to l.category, "Location" to s.city))
                scope.launch { withContext(Dispatchers.IO) { marketplacePhotos(app, l) } }
                ctx.openUrl("https://www.facebook.com/marketplace/create/item")
            }
        }
        Text("Facebook ke upar ek golden button aayega — tap karein, har field ek tap mein copy. Photos gallery mein khud save ho jati hain.", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(vertical = 6.dp))
        listOf("Photos gallery mein", "Title copy", "Price copy", "Description copy", "Marketplace kholo").forEachIndexed { i, t ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                when (i) {
                    0 -> scope.launch {
                        val n = withContext(Dispatchers.IO) {
                            var c = 0
                            designFile(app, l, PosterFormat.SQUARE).takeIf { it.exists() }?.let { if (app.images.toGallery(it, "Marketplace360/${l.code}") != null) c++ }
                            c + marketplacePhotos(app, l)
                        }
                        ctx.toast("$n photos → Pictures/Marketplace360/${l.code}")
                    }
                    1 -> ctx.copy("Title", l.title)
                    2 -> ctx.copy("Price", ((l.price ?: 0) / 100).toString())
                    3 -> ctx.copy("Description", l.description.ifBlank { CopyWriter.description(l, s) })
                    else -> ctx.openUrl("https://www.facebook.com/marketplace/create/item")
                }
                done = maxOf(done, i + 1)
            }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(if (done > i) Green else Card), contentAlignment = Alignment.Center) {
                    Text(if (done > i) "✓" else "${i + 1}", color = if (done > i) Color.White else Gold, style = MaterialTheme.typography.labelMedium)
                }
                WGap(10.dp)
                Text(t, color = Ink, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// =====================================================================
// PLATFORM STUDIO — images for every platform + video ad
// =====================================================================

private fun trimTransparent(b: Bitmap): Bitmap {
    val w = b.width; val h = b.height
    val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
    var l = w; var t = h; var r = -1; var bt = -1
    for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 16) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
    if (r < l || bt < t) return b
    return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
}

@Composable
fun PlatformStudioScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val l0 by remember { app.repo.listing(id) }.collectAsState(initial = null)
    var template by rememberSaveable { mutableStateOf(s.posterTemplate) }
    var badge by rememberSaveable { mutableStateOf("Best Price") }
    var imageRef by remember { mutableStateOf("") }
    var cutout by remember { mutableStateOf(false) }
    var product by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var version by remember { mutableIntStateOf(0) }
    val l = l0
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris: List<Uri> ->
        val cur = l ?: return@rememberLauncherForActivityResult
        scope.launch {
            val refs = withContext(Dispatchers.IO) { uris.mapNotNull { app.images.importPicked(it) } }
            if (refs.isNotEmpty()) { app.repo.setImages(cur.id, cur.imageList + refs); imageRef = refs.first() }
        }
    }
    LaunchedEffect(l?.id) { if (l != null && imageRef.isBlank()) imageRef = l.mainImage.orEmpty() }
    LaunchedEffect(imageRef, cutout) {
        product = withContext(Dispatchers.IO) {
            val b = if (imageRef.isBlank()) null else app.images.load(imageRef, 1100)
            if (b == null || !cutout) b else when (val r = BgRemover.cutout(b)) { is BgResult.Ok -> runCatching { trimTransparent(r.cutout) }.getOrDefault(r.cutout); is BgResult.Fail -> b }
        }
    }
    fun spec(x: Listing, f: String) = PosterSpec(format = f, template = template, title = x.title, subtitle = listOf(x.brand, x.model).filter { it.isNotBlank() }.joinToString(" • "),
        price = x.price, oldPrice = x.oldPrice, badge = badge, bullets = x.featureList.take(4), business = s.businessName, phone = s.phone,
        footer = listOf(s.city, s.deliveryText).filter { it.isNotBlank() }.joinToString(" • "))
    LaunchedEffect(l?.title, l?.price, template, badge, product) {
        val x = l ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) { app.posters.render(spec(x, PosterFormat.STATUS), product, 0.35f) }
    }

    Page("Images & video", l?.title, onBack = { nav.popBackStack() }) { pad ->
        if (l == null) return@Page
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Section("1. Photo")
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                l.imageList.forEach { ref ->
                    Box(Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(if (ref == imageRef) 2.5.dp else 1.dp, if (ref == imageRef) Gold else Line, RoundedCornerShape(12.dp)).clickable { imageRef = ref }) {
                        AsyncImage(ref, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                    }
                }
                Box(Modifier.size(66.dp).clip(RoundedCornerShape(12.dp)).background(Card2).clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    contentAlignment = Alignment.Center) { Icon(Icons.Outlined.AddPhotoAlternate, null, tint = Gold) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AI background remove", color = Ink, style = MaterialTheme.typography.bodyMedium)
                    Text("Product kaat kar premium background par", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Switch(cutout, { cutout = it }, colors = SwitchDefaults.colors(checkedTrackColor = Gold))
            }
            Section("2. Design style")
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterTemplates.all.forEach { t ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { template = t.id }) {
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(t.bg1), Color(t.bg2))))
                            .border(if (template == t.id) 3.dp else 1.dp, if (template == t.id) Brass else Line, CircleShape), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(Color(t.accent)))
                        }
                        Text(t.name, color = if (template == t.id) Gold else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            Field(badge, { badge = it }, "Badge (Best Price, New, Limited stock…)")
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth(0.55f).aspectRatio(9f / 16f).clip(RoundedCornerShape(18.dp)).border(1.5.dp, Brass, RoundedCornerShape(18.dp)).background(Card2)) {
                    preview?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                }
            }
            Section("3. Har platform ki image")
            busy?.let { Text(it, color = Gold, style = MaterialTheme.typography.labelMedium); LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = Gold, trackColor = Card2) }
            GoldButton("Sab 6 platforms ki images banao", Modifier.fillMaxWidth(), Icons.Outlined.AutoAwesome, enabled = busy == null) {
                busy = "Ban rahi hain…"; progress = 0f
                scope.launch {
                    PosterFormat.all.forEachIndexed { i, f ->
                        busy = "${PosterFormat.label(f)}…"
                        withContext(Dispatchers.Default) {
                            val bmp = app.posters.render(spec(l, f), product, 1f)
                            val out = designFile(app, l, f)
                            java.io.FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                            bmp.recycle()
                            withContext(Dispatchers.IO) { runCatching { app.images.toGallery(out, "Marketplace360/${l.code}") } }
                        }
                        progress = (i + 1f) / PosterFormat.all.size
                    }
                    app.repo.setPoster(l.id, designFile(app, l, PosterFormat.STATUS).absolutePath)
                    app.settings.update { it.copy(posterTemplate = template) }
                    busy = null; version++
                    ctx.toast("6 images tayyar — gallery: Pictures/Marketplace360/${l.code}")
                }
            }
            key(version) {
                PosterFormat.all.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { f ->
                            val file = designFile(app, l, f)
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).padding(8.dp)) {
                                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Card2), contentAlignment = Alignment.Center) {
                                    if (file.exists()) AsyncImage(file, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                                    else Text(PosterFormat.ratio(f), color = Muted, style = MaterialTheme.typography.labelMedium)
                                }
                                Gap(6.dp)
                                Text(PosterFormat.label(f), color = Ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                Text(PosterFormat.ratio(f), color = Muted, style = MaterialTheme.typography.labelSmall)
                                Row {
                                    TextButton(onClick = { if (file.exists()) Share.files(app, ctx, listOf(file), "image/jpeg", null, CopyWriter.caption(l, s)) else ctx.toast("Pehle banayein") }, contentPadding = PaddingValues(4.dp)) { Text("Share", color = Gold) }
                                    TextButton(onClick = { if (file.exists() && Share.installed(ctx, Share.CANVA)) Share.files(app, ctx, listOf(file), "image/jpeg", Share.CANVA, null) else if (!Share.installed(ctx, Share.CANVA)) ctx.openUrl("https://play.google.com/store/apps/details?id=${Share.CANVA}") else ctx.toast("Pehle banayein") },
                                        contentPadding = PaddingValues(4.dp)) { Text("Canva", color = Brass) }
                                }
                            }
                        }
                    }
                }
            }
            Text("Shopify aur Etsy ki images saaf (bina text) banti hain — un platforms ka yehi qanoon / pattern hai. Canva button image ko Canva app mein edit ke liye bhejta hai.",
                color = Muted, style = MaterialTheme.typography.labelSmall)

            Section("4. Video ad (WhatsApp / Reels)")
            Glass {
                Text("9 second: product zoom → features → price → WhatsApp number. Phone par hi banti hai.", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(8.dp)
                GoldButton(if (l.videoFile.isBlank()) "Video banao" else "Video dobara banao", Modifier.fillMaxWidth(), Icons.Outlined.Movie, enabled = busy == null) {
                    busy = "Video ban rahi hai…"; progress = 0f
                    scope.launch {
                        val vs = VideoSpec(template, l.title, listOf(l.brand, l.model).filter { it.isNotBlank() }.joinToString(" • "), l.price, l.oldPrice, badge,
                            l.featureList, s.businessName, s.phone, listOf(s.city, s.deliveryText).filter { it.isNotBlank() }.joinToString(" • "))
                        val out = File(app.images.outDir, "${l.code}_ad_${System.currentTimeMillis()}.mp4")
                        withContext(Dispatchers.Default) { runCatching { app.video.make(vs, product, out) { p -> progress = p } } }
                            .onSuccess { f -> withContext(Dispatchers.IO) { runCatching { app.video.toGallery(f) } }; app.repo.setVideo(l.id, f.absolutePath); ctx.toast("Video tayyar — Movies/Marketplace360") }
                            .onFailure { ctx.toast("Video nahi bani: ${it.message?.take(80)}") }
                        busy = null
                    }
                }
                val vf = l.videoFile.takeIf { it.isNotBlank() && File(it).exists() }
                if (vf != null) {
                    Gap(10.dp)
                    Box(Modifier.fillMaxWidth(0.6f).aspectRatio(9f / 16f).clip(RoundedCornerShape(16.dp)).background(Color.Black).align(Alignment.CenterHorizontally)) {
                        AndroidView(factory = { c -> VideoView(c).apply { setVideoURI(Uri.fromFile(File(vf))); setMediaController(MediaController(c)); setOnPreparedListener { mp -> mp.isLooping = true; start() } } },
                            update = { v -> v.setVideoURI(Uri.fromFile(File(vf))); v.start() }, modifier = Modifier.fillMaxSize())
                    }
                    Gap(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoldButton("WhatsApp Status", Modifier.weight(1f), Icons.Outlined.Bolt) { Share.files(app, ctx, listOf(File(vf)), "video/mp4", Share.wa(ctx), CopyWriter.caption(l, s)) }
                        GhostButton("Instagram / FB", Modifier.weight(1f)) { Share.files(app, ctx, listOf(File(vf)), "video/mp4", null, CopyWriter.caption(l, s)) }
                    }
                }
            }
            GhostButton("Wapas product par", Modifier.fillMaxWidth(), Icons.Outlined.ArrowBack) { nav.popBackStack() }
        }
    }
}
