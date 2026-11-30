package com.tayyab.marketplace.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.core.Dates
import com.tayyab.marketplace.core.UrlValidator
import com.tayyab.marketplace.domain.PricingEngine
import com.tayyab.marketplace.intel.EventKind
import com.tayyab.marketplace.intel.MatrixResult
import com.tayyab.marketplace.intel.PriceSuggestion
import com.tayyab.marketplace.intel.RivalEntity
import com.tayyab.marketplace.intel.RivalPlatform
import com.tayyab.marketplace.intel.RivalProductRow
import com.tayyab.marketplace.intel.SyncReport
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.LocalSaleTheme
import com.tayyab.marketplace.ui.theme.Negative
import com.tayyab.marketplace.ui.theme.Positive
import com.tayyab.marketplace.ui.theme.Warning
import com.tayyab.marketplace.work.IntelWorker
import kotlinx.coroutines.launch

private fun kindColor(kind: String): Color = when (kind) {
    EventKind.DROP, EventKind.SALE -> Positive
    EventKind.RISE, EventKind.OUT, EventKind.GONE -> Negative
    EventKind.NEW, EventKind.BACK -> Color(0xFF2563EB)
    EventKind.AD -> Color(0xFF9333EA)
    else -> Warning
}

private fun ago(t: Long?): String {
    if (t == null) return "kabhi nahi"
    val m = (System.currentTimeMillis() - t) / 60_000
    return when {
        m < 1 -> "abhi"
        m < 60 -> "$m min pehle"
        m < 24 * 60 -> "${m / 60} ghante pehle"
        else -> "${m / (24 * 60)} din pehle"
    }
}

@Composable
private fun ChangeBadge(row: RivalProductRow) {
    val prev = row.prevPrice; val p = row.price
    if (prev != null && p != null && prev != p && prev > 0) {
        val pct = (p - prev) * 1000 / prev
        val down = p < prev
        Pill((if (down) "▼ " else "▲ ") + "%.1f%%".format(kotlin.math.abs(pct) / 10.0), if (down) Positive else Negative)
    }
}

// =====================================================================
// INTEL TAB
// =====================================================================

@Composable
fun IntelScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rivals by app.intel.rivals().collectAsState(initial = emptyList())
    val catalog by app.intel.catalogCount().collectAsState(initial = 0)
    val watchedN by app.intel.watchedCount().collectAsState(initial = 0)
    val adsN by app.intel.adCount().collectAsState(initial = 0)
    val outdated by app.intel.outdatedPosters().collectAsState(initial = 0)
    val since = remember { System.currentTimeMillis() - 24L * 3600 * 1000 }
    val drops by remember { app.intel.eventsSince(since, EventKind.DROP) }.collectAsState(initial = 0)
    val news by remember { app.intel.eventsSince(since, EventKind.NEW) }.collectAsState(initial = 0)
    var kind by rememberSaveable { mutableStateOf("") }
    val events by remember(kind) { app.intel.events(0, kind, 150) }.collectAsState(initial = emptyList())
    var busy by remember { mutableStateOf<String?>(null) }
    var reports by remember { mutableStateOf<List<SyncReport>?>(null) }
    val theme = LocalSaleTheme.current
    val rivalName = rivals.associate { it.id to it.name }

    fun syncAll() {
        if (busy != null) return
        busy = "Shuru…"
        scope.launch {
            val r = runCatching { app.intel.syncAll { busy = it } }.getOrElse { emptyList() }
            busy = null
            reports = r
            app.intel.markEventsRead()
        }
    }

    Screen(
        title = "Competitor Intel",
        subtitle = "Rivals ki price, naye products aur ads — ek jagah",
        actions = {
            IconButton(onClick = { nav.navigate(Routes.rivalEdit(0)) }) { Icon(Icons.Outlined.AddBusiness, "Add competitor") }
            IconButton(onClick = { syncAll() }) { Icon(Icons.Outlined.Sync, "Sync") }
        }
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                val on = theme.onGradient
                GradientCard(padding = 18.dp) {
                    Text("Market Radar", color = on.copy(alpha = 0.85f), style = MaterialTheme.typography.labelLarge)
                    Text("$catalog products track ho rahe hain", color = on, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Gap(8.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        MiniStat("$drops", "24h price kam", on)
                        MiniStat("$news", "24h naye", on)
                        MiniStat("$watchedN", "Watchlist", on)
                        MiniStat("$adsN", "Ads", on)
                    }
                    Gap(12.dp)
                    if (busy != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = on, trackColor = on.copy(alpha = 0.25f))
                        Gap(6.dp)
                        Text(busy.orEmpty(), color = on, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Button(
                            onClick = { syncAll() },
                            colors = ButtonDefaults.buttonColors(containerColor = on, contentColor = theme.primary)
                        ) { Icon(Icons.Outlined.Sync, null); WGap(6.dp); Text("Sab competitors abhi check karo") }
                        Gap(4.dp)
                        Text("Auto check: har ${app.settings.current.rivalHours} ghante • tabdeeli par notification", color = on.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActionTile(Icons.Outlined.CompareArrows, "Price Matrix", Modifier.weight(1f)) { nav.navigate(Routes.compare()) }
                    ActionTile(Icons.Outlined.NotificationsActive, "Watchlist", Modifier.weight(1f)) { nav.navigate(Routes.rivalCatalog(0, "watched")) }
                    ActionTile(Icons.Outlined.Campaign, "Ad Spy", Modifier.weight(1f)) { nav.navigate(Routes.ADS_ALL) }
                    ActionTile(Icons.Outlined.Palette, if (outdated > 0) "Posters ($outdated)" else "Posters", Modifier.weight(1f)) { nav.navigate(Routes.POSTERS) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { nav.navigate(Routes.rivalCatalog(0, "sale")) }, modifier = Modifier.weight(1f)) { Text("Sab sales") }
                    OutlinedButton(onClick = { nav.navigate(Routes.rivalCatalog(0, "drop")) }, modifier = Modifier.weight(1f)) { Text("Price kam") }
                    OutlinedButton(onClick = { nav.navigate(Routes.DISCOVER) }, modifier = Modifier.weight(1f)) { Text("Discover") }
                }
            }
            item { SectionTitle("Competitors (${rivals.size})", action = "+ Add", onAction = { nav.navigate(Routes.rivalEdit(0)) }) }
            items(rivals, key = { it.id }) { r ->
                RivalCard(r,
                    onCatalog = { nav.navigate(Routes.rivalCatalog(r.id)) },
                    onAds = { nav.navigate(Routes.adSpy(r.id)) },
                    onEdit = { nav.navigate(Routes.rivalEdit(r.id)) },
                    onSync = {
                        if (busy == null) {
                            busy = "${r.name}…"
                            scope.launch {
                                val rep = app.intel.sync(r) { page, n -> busy = "${r.name}: page $page • $n products" }
                                busy = null
                                reports = listOf(rep)
                            }
                        }
                    }
                )
            }
            item { SectionTitle("Taaza tabdeeliyan") }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("" to "Sab", EventKind.DROP to "Price kam", EventKind.RISE to "Price zyada", EventKind.NEW to "Naye",
                        EventKind.SALE to "Sale", EventKind.OUT to "Stock khatam", EventKind.AD to "Ads").forEach { (k, l) ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(l) })
                    }
                }
            }
            if (events.isEmpty()) {
                item {
                    EmptyState("events", "Abhi koi tabdeeli nahi",
                        "Pehli dafa \"Sab competitors abhi check karo\" dabayein. Us ke baad jab bhi koi price badlegi, naya product aayega ya sale lagegi — yahan aur notification mein dikhega.",
                        icon = Icons.Outlined.Radar)
                }
            }
            items(events, key = { it.id }) { e ->
                SCard(onClick = { e.rivalProductId?.let { nav.navigate(Routes.rivalItem(it)) } }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Pill(EventKind.label(e.kind), kindColor(e.kind))
                        WGap(6.dp)
                        Text(rivalName[e.rivalId].orEmpty(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(ago(e.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Gap(4.dp)
                    Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (e.oldPrice != null || e.newPrice != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (e.oldPrice != null && e.newPrice != null && e.oldPrice != e.newPrice) {
                                Text(money(e.oldPrice), style = MaterialTheme.typography.labelMedium, textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("  →  ", style = MaterialTheme.typography.labelMedium)
                            }
                            Text(money(e.newPrice ?: e.oldPrice), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = kindColor(e.kind))
                        }
                    }
                }
            }
        }
    }

    reports?.let { list ->
        AlertDialog(
            onDismissRequest = { reports = null },
            title = { Text("Sync result") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (list.isEmpty()) Text("Koi competitor sync nahi hua.")
                    list.forEach { r ->
                        Text(r.rival.name, fontWeight = FontWeight.Bold)
                        Text(if (r.ok) "${r.total} products • ${r.summary()}\n${r.message}" else r.message,
                            color = if (r.ok) MaterialTheme.colorScheme.onSurface else Negative, style = MaterialTheme.typography.bodySmall)
                        r.watched.forEach { w ->
                            Text("• ${w.item.title.take(50)}: ${money(w.oldPrice)} → ${money(w.newPrice)}" +
                                (w.suggestion?.suggested?.let { "  (meri nayi price: ${money(it)})" } ?: ""),
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { reports = null }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { reports = null; IntelWorker.runNow(ctx) }) { Text("Background mein bhi") } }
        )
    }
}

@Composable
private fun MiniStat(v: String, l: String, on: Color) {
    Column {
        Text(v, color = on, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(l, color = on.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun RivalCard(r: RivalEntity, onCatalog: () -> Unit, onAds: () -> Unit, onEdit: () -> Unit, onSync: () -> Unit) {
    val col = Color(r.color.toInt())
    SCard(onClick = onCatalog) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(col.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Text(r.name.take(1).uppercase(), color = col, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
            WGap(10.dp)
            Column(Modifier.weight(1f)) {
                Text(r.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${UrlValidator.host(r.homeUrl)} • ${r.productCount} products • ${ago(r.lastSyncAt)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!r.enabled) Pill("Off", Warning)
            IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, "Edit") }
        }
        if (r.lastError.isNotBlank()) {
            Gap(4.dp)
            Text(r.lastError, style = MaterialTheme.typography.labelSmall, color = Warning, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onCatalog, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("Catalogue", maxLines = 1) }
            FilledTonalButton(onClick = onAds, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("FB Ads", maxLines = 1) }
            FilledTonalButton(onClick = onSync, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp), enabled = r.platform != RivalPlatform.MANUAL) { Text("Sync", maxLines = 1) }
        }
    }
}

// =====================================================================
// CATALOGUE (one store or all stores)
// =====================================================================

@Composable
fun RivalCatalogScreen(nav: NavHostController, rivalId: Long, initialFilter: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val rival by remember { app.intel.rival(rivalId) }.collectAsState(initial = null)
    var q by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var sort by rememberSaveable { mutableStateOf("latest") }
    val rows by remember(q) { app.intel.search(rivalId, q, if (q.isBlank()) 1500 else 400) }.collectAsState(initial = emptyList())
    val shown = remember(rows, filter, sort) {
        rows.filter {
            when (filter) {
                "sale" -> it.oldPrice != null && it.price != null && it.oldPrice > it.price
                "drop" -> it.prevPrice != null && it.price != null && it.price < it.prevPrice
                "rise" -> it.prevPrice != null && it.price != null && it.price > it.prevPrice
                "watched" -> it.watched || it.myProductId != null
                "out" -> !it.available
                "new" -> System.currentTimeMillis() - it.firstSeen < 7L * 24 * 3600 * 1000
                else -> true
            }
        }.let { list ->
            when (sort) {
                "low" -> list.sortedBy { it.price ?: Long.MAX_VALUE }
                "high" -> list.sortedByDescending { it.price ?: 0 }
                "off" -> list.sortedByDescending { r -> if (r.oldPrice != null && r.price != null && r.oldPrice > 0) (r.oldPrice - r.price) * 100 / r.oldPrice else 0 }
                else -> list
            }
        }
    }
    Screen(
        title = rival?.name ?: if (filter == "watched") "Watchlist" else "Sab competitors",
        subtitle = "${shown.size} products",
        onBack = { nav.popBackStack() },
        actions = { if (rivalId > 0) IconButton(onClick = { nav.navigate(Routes.adSpy(rivalId)) }) { Icon(Icons.Outlined.Campaign, "Ads") } }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                value = q, onValueChange = { q = it }, singleLine = true,
                placeholder = { Text("Model ya naam (jaise WF-2542, air fryer)") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), shape = RoundedCornerShape(14.dp)
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("" to "Sab", "sale" to "Sale", "drop" to "Price kam", "rise" to "Price zyada", "new" to "Naye (7 din)", "watched" to "Watchlist", "out" to "Stock khatam").forEach { (k, l) ->
                    FilterChip(selected = filter == k, onClick = { filter = k }, label = { Text(l) })
                }
                Dropdown("Sort", listOf("latest", "low", "high", "off"), sort, { sort = it }, Modifier.width(150.dp)) {
                    when (it) { "low" -> "Sasta pehle"; "high" -> "Mehnga pehle"; "off" -> "Zyada discount"; else -> "Taaza" }
                }
            }
            if (shown.isEmpty()) {
                EmptyState("catalog", if (rows.isEmpty()) "Catalogue khali hai" else "Is filter mein kuch nahi",
                    if (rows.isEmpty()) "Intel tab par \"Sync\" dabayein — store ke tamam products yahan aa jayenge." else "Filter badal kar dekhein.",
                    icon = Icons.Outlined.Inventory2)
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { r ->
                    RivalRowCard(r, showStore = rivalId == 0L, onClick = { nav.navigate(Routes.rivalItem(r.id)) },
                        onWatch = { scope.launch { app.intel.setWatched(r.id, !r.watched) } })
                }
            }
        }
    }
}

@Composable
private fun RivalRowCard(r: RivalProductRow, showStore: Boolean, onClick: () -> Unit, onWatch: () -> Unit) {
    SCard(onClick = onClick, padding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(r.imageUrl, 62.dp)
            WGap(10.dp)
            Column(Modifier.weight(1f)) {
                Text(r.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (showStore) Text(r.rivalName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(money(r.price), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (r.oldPrice != null && r.price != null && r.oldPrice > r.price) {
                        WGap(6.dp)
                        Text(money(r.oldPrice), style = MaterialTheme.typography.labelSmall, textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        WGap(4.dp)
                        Pill("-${(r.oldPrice - r.price) * 100 / r.oldPrice}%", Positive)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChangeBadge(r)
                    if (!r.available) Pill("Out of stock", Negative)
                    if (r.myProductId != null) Pill("Mera product", Color(0xFF2563EB))
                }
            }
            IconButton(onClick = onWatch) {
                Icon(if (r.watched) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationAdd, "Watch",
                    tint = if (r.watched) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// =====================================================================
// ONE COMPETITOR PRODUCT
// =====================================================================

@Composable
fun RivalItemScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val item by remember { app.intel.product(id) }.collectAsState(initial = null)
    val history by remember { app.intel.history(id) }.collectAsState(initial = emptyList())
    val rivals by app.intel.rivals().collectAsState(initial = emptyList())
    val myRows by app.repo.productRows().collectAsState(initial = emptyList())
    var matrix by remember { mutableStateOf<MatrixResult?>(null) }
    var suggestion by remember { mutableStateOf<PriceSuggestion?>(null) }
    var linkDialog by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf(false) }
    val it0 = item
    LaunchedEffect(it0?.id, it0?.price, it0?.myProductId) {
        if (it0 != null) {
            matrix = app.intel.matrixFor(it0.id)
            suggestion = it0.myProductId?.let { app.intel.suggest(it) }
        }
    }
    val rivalName = rivals.firstOrNull { it.id == it0?.rivalId }?.name.orEmpty()
    Screen(title = rivalName.ifBlank { "Product" }, subtitle = it0?.title, onBack = { nav.popBackStack() }) { pad ->
        if (it0 == null) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }; return@Screen }
        val rp = it0
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SCard {
                if (rp.imageUrl.isNotBlank()) {
                    AsyncImage(rp.imageUrl, null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)).background(Color.White))
                    Gap(8.dp)
                }
                Text(rp.title, style = MaterialTheme.typography.titleMedium)
                if (rp.brand.isNotBlank() || rp.modelKey.isNotBlank()) Text(listOf(rp.brand, rp.modelKey.split(' ').firstOrNull().orEmpty()).filter { it.isNotBlank() }.joinToString(" • "),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap(6.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(money(rp.price), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    if (rp.oldPrice != null && rp.price != null && rp.oldPrice > rp.price) {
                        WGap(8.dp)
                        Text(money(rp.oldPrice), textDecoration = TextDecoration.LineThrough, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        WGap(6.dp); Pill("-${rp.discountPct}%", Positive)
                    }
                }
                if (rp.prevPrice != null && rp.price != null && rp.prevPrice != rp.price) {
                    Text("Pehle ${money(rp.prevPrice)} thi • ${ago(rp.lastChangedAt)}", style = MaterialTheme.typography.labelMedium,
                        color = if (rp.price < rp.prevPrice) Positive else Negative)
                }
                if (!rp.available) Text("Out of stock", color = Negative, style = MaterialTheme.typography.labelLarge)
                Gap(8.dp)
                Wrap {
                    FilledTonalButton(onClick = { scope.launch { app.intel.setWatched(rp.id, !rp.watched) } }) {
                        Icon(if (rp.watched) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationAdd, null); WGap(4.dp)
                        Text(if (rp.watched) "Watching" else "Watch karo")
                    }
                    OutlinedButton(onClick = { nav.navigate(Routes.browser(rp.url, "import")) }) { Text("Website") }
                    OutlinedButton(onClick = { ctx.copy("Link", rp.url) }) { Text("Link copy") }
                }
            }

            // ---- my product link / suggestion ----
            SCard {
                Text("Mera business", style = MaterialTheme.typography.titleMedium)
                Gap(4.dp)
                val mine = myRows.firstOrNull { it.id == rp.myProductId }
                if (mine != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { nav.navigate(Routes.product(mine.id)) }) {
                        Thumb(mine.mainImage, 44.dp); WGap(8.dp)
                        Column(Modifier.weight(1f)) {
                            Text("${mine.sku} • ${mine.title}", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            Text("Meri price: ${money(mine.myPrice)}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    suggestion?.let { s ->
                        Gap(6.dp)
                        SuggestionBox(s,
                            onApply = { price -> scope.launch { app.repo.applyPrice(s.productId, price); suggestion = app.intel.suggest(s.productId); ctx.toast("Price update: ${money(price)}") } },
                            onPoster = { nav.navigate(Routes.posterFor(productId = s.productId, rivalProductId = rp.id)) })
                    }
                    TextButton(onClick = { scope.launch { app.intel.link(rp.id, null) } }) { Text("Link hatao") }
                } else {
                    Text("Ye product aap bhi bechte hain? Link karein — phir is ki har price change par aap ko nayi price ka mashwara aur poster update milega.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap(6.dp)
                    Wrap {
                        Button(onClick = { importDialog = true }) { Text("Mere products mein add") }
                        OutlinedButton(onClick = { linkDialog = true }, enabled = myRows.isNotEmpty()) { Text("Pehle se mojood se link") }
                    }
                }
                Gap(4.dp)
                OutlinedButton(onClick = { nav.navigate(Routes.posterFor(productId = rp.myProductId ?: 0, rivalProductId = rp.id)) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Palette, null); WGap(6.dp); Text("Status / Marketplace poster banao")
                }
            }

            // ---- profit calculator ----
            ProfitBox(defaultCost = matrix?.lowest?.row?.price ?: rp.price, market = matrix?.lowest?.row?.price ?: rp.price)

            // ---- same item in other stores ----
            SCard {
                Text("Doosre stores par yehi product", style = MaterialTheme.typography.titleMedium)
                val m = matrix
                if (m == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else MatrixList(m, highlightId = rp.id) { nav.navigate(Routes.rivalItem(it)) }
                TextButton(onClick = { nav.navigate(Routes.compare(rp.title)) }) { Text("Price Matrix mein kholo") }
            }

            if (history.size >= 2) {
                SCard {
                    Text("Price history", style = MaterialTheme.typography.titleMedium)
                    Gap(6.dp)
                    PriceChart(history.map { it.at to it.price })
                    Text("${Dates.format(history.first().at)} → ${Dates.format(history.last().at)} • low ${money(history.minOf { it.price })} • high ${money(history.maxOf { it.price })}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (linkDialog) {
            AlertDialog(onDismissRequest = { linkDialog = false }, title = { Text("Kis product se link karein?") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 420.dp)) {
                        items(myRows, key = { it.id }) { p ->
                            Row(Modifier.fillMaxWidth().clickable {
                                scope.launch { app.intel.link(rp.id, p.id); linkDialog = false; ctx.toast("Link ho gaya") }
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Thumb(p.mainImage, 40.dp); WGap(8.dp)
                                Text("${p.sku} • ${p.title}", maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { linkDialog = false }) { Text("Band") } })
        }
        if (importDialog) {
            ImportDialog(rp.price, onDismiss = { importDialog = false }) { myPrice ->
                importDialog = false
                scope.launch {
                    val pid = app.intel.importAsMyProduct(rp, rivalName, myPrice)
                    ctx.toast("Product add ho gaya")
                    nav.navigate(Routes.product(pid))
                }
            }
        }
    }
}

@Composable
private fun ImportDialog(theirPrice: Long?, onDismiss: () -> Unit, onOk: (Long?) -> Unit) {
    val app = LocalApp.current
    val suggested = remember(theirPrice) {
        theirPrice?.let { PricingEngine.calculate(app.repo.pricingInput(it, app.settings.current, null)).recommended.price }
    }
    var price by remember { mutableStateOf(com.tayyab.marketplace.core.Money.toEditText(suggested)) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Mere products mein add") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Competitor ki price aap ki cost mani jayegi: ${money(theirPrice)}", style = MaterialTheme.typography.bodySmall)
                MoneyField(price, { price = it }, "Meri selling price (Rs)", supporting = suggested?.let { "Mashwara: ${money(it)}" })
            }
        },
        confirmButton = { TextButton(onClick = { onOk(parseMoney(price)) }) { Text("Add") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun SuggestionBox(s: PriceSuggestion, onApply: (Long) -> Unit, onPoster: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Price mashwara", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        if (s.marketLow != null) KeyValue("Sab se sasta (${s.marketLowStore})", money(s.marketLow))
        if (s.cost != null) KeyValue("Meri cost", money(s.cost))
        KeyValue("Meri abhi ki price", money(s.myPrice))
        if (s.suggested != null) KeyValue("Nayi price", money(s.suggested), valueColor = MaterialTheme.colorScheme.primary, bold = true)
        if (s.profitAtSuggested != null) KeyValue("Profit", money(s.profitAtSuggested), valueColor = if (s.profitAtSuggested >= 0) Positive else Negative)
        Text(s.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.suggested != null && s.suggested != s.myPrice) Button(onClick = { onApply(s.suggested) }) { Text("Ye price lagao") }
            OutlinedButton(onClick = onPoster) { Text("Poster update") }
        }
    }
}

/** Live profit calculator: what do I earn if I buy at [defaultCost] and sell at X? */
@Composable
fun ProfitBox(defaultCost: Long?, market: Long?) {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    var costTxt by remember(defaultCost) { mutableStateOf(com.tayyab.marketplace.core.Money.toEditText(defaultCost)) }
    val cost = parseMoney(costTxt)
    val res = remember(cost, market, s) { cost?.let { PricingEngine.calculate(app.repo.pricingInput(it, s, market)) } }
    var sellTxt by remember(res?.recommended?.price) { mutableStateOf(com.tayyab.marketplace.core.Money.toEditText(res?.recommended?.price)) }
    val sell = parseMoney(sellTxt)
    SCard {
        Text("Mera profit calculator", style = MaterialTheme.typography.titleMedium)
        Gap(6.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MoneyField(costTxt, { costTxt = it }, "Meri cost", Modifier.weight(1f))
            MoneyField(sellTxt, { sellTxt = it }, "Bechne ki price", Modifier.weight(1f))
        }
        if (cost != null && sell != null) {
            val profit = PricingEngine.profitAt(sell, app.repo.pricingInput(cost, s, market))
            Gap(6.dp)
            KeyValue("Delivery + packing + COD + return risk", money(sell - cost - profit))
            KeyValue("Mera asal profit", money(profit), valueColor = if (profit >= 0) Positive else Negative, bold = true)
            if (market != null) KeyValue("Market (sab se sasta)", money(market))
        }
        res?.let { r ->
            Gap(6.dp)
            Wrap {
                r.options.forEach { o ->
                    AssistChip(onClick = { sellTxt = com.tayyab.marketplace.core.Money.toEditText(o.price) },
                        label = { Text("${o.label}: ${money(o.price)} (+${money(o.profit)})") })
                }
            }
            r.warning?.let { Text(it, color = Warning, style = MaterialTheme.typography.labelSmall) }
        }
        Text("Settings: delivery ${money(s.deliveryCost)}, packing ${money(s.packaging)}, COD ${com.tayyab.marketplace.core.Money.formatBp(s.codFeeBp)}",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun MatrixList(m: MatrixResult, highlightId: Long = 0, onOpen: (Long) -> Unit) {
    if (m.cells.isEmpty()) {
        Text("Kisi aur store par match nahi mila (pehle sab competitors sync karein).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val low = m.lowest?.row?.id
    m.cells.forEach { c ->
        val r = c.row
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(if (r.id == low) Positive.copy(alpha = 0.10f) else Color.Transparent)
                .clickable { onOpen(r.id) }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Thumb(r.imageUrl, 40.dp); WGap(8.dp)
            Column(Modifier.weight(1f)) {
                Text(r.rivalName + if (r.id == highlightId) " (ye)" else "", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(r.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (c.score < 85) Text("Match ${c.score}% — check karein", style = MaterialTheme.typography.labelSmall, color = Warning)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(money(r.price), fontWeight = FontWeight.Bold, color = if (r.id == low) Positive else MaterialTheme.colorScheme.onSurface)
                if (!r.available) Text("Out of stock", color = Negative, style = MaterialTheme.typography.labelSmall)
                else if (r.id == low) Text("Sab se sasta", color = Positive, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    val lo = m.lowest?.row?.price; val hi = m.highest?.row?.price
    if (lo != null && hi != null && hi > lo) {
        Gap(4.dp)
        Text("Farq: ${money(hi - lo)} (${(hi - lo) * 100 / hi}%)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun PriceChart(points: List<Pair<Long, Long>>) {
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        if (points.size < 2) return@Canvas
        val minX = points.minOf { it.first }.toFloat(); val maxX = points.maxOf { it.first }.toFloat()
        val minY = points.minOf { it.second }.toFloat(); val maxY = points.maxOf { it.second }.toFloat()
        val rx = (maxX - minX).takeIf { it > 0 } ?: 1f
        val ry = (maxY - minY).takeIf { it > 0 } ?: 1f
        fun px(x: Long) = (x - minX) / rx * size.width
        fun py(y: Long) = size.height - 8f - (y - minY) / ry * (size.height - 16f)
        for (i in 0..3) { val yy = size.height * i / 3f; drawLine(grid, Offset(0f, yy), Offset(size.width, yy), 1f) }
        val path = Path()
        points.forEachIndexed { i, (x, y) ->
            // step line: price holds until the next change
            if (i == 0) path.moveTo(px(x), py(y)) else { path.lineTo(px(x), py(points[i - 1].second)); path.lineTo(px(x), py(y)) }
        }
        path.lineTo(size.width, py(points.last().second))
        drawPath(path, color, style = Stroke(5f))
        points.forEach { (x, y) -> drawCircle(color, 6f, Offset(px(x), py(y))) }
    }
}

// =====================================================================
// PRICE MATRIX
// =====================================================================

@Composable
fun CompareScreen(nav: NavHostController, initial: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var q by rememberSaveable { mutableStateOf(initial) }
    var result by remember { mutableStateOf<MatrixResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun run() { if (q.isBlank()) return; busy = true; scope.launch { result = app.intel.matrix(q); busy = false } }
    LaunchedEffect(Unit) { if (initial.isNotBlank()) run() }
    Screen(title = "Price Matrix", subtitle = "Ek product — sab stores ki price", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                placeholder = { Text("Model number ya naam: HMW-20MPB, TCL 43P79K…") },
                trailingIcon = { IconButton(onClick = { run() }) { Icon(Icons.Outlined.Search, "Search") } })
            Button(onClick = { run() }, enabled = !busy && q.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Dhoond raha hoon…" else "Compare karo") }
            result?.let { m ->
                if (m.codes.isNotEmpty()) Text("Model codes: ${m.codes.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SCard { MatrixList(m) { nav.navigate(Routes.rivalItem(it)) } }
                val low = m.lowest?.row
                ProfitBox(defaultCost = low?.price, market = low?.price)
                if (low != null) {
                    Button(onClick = { nav.navigate(Routes.posterFor(rivalProductId = low.id)) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.Palette, null); WGap(6.dp); Text("Is product ka poster banao")
                    }
                }
            }
            if (result == null) {
                Text("Tip: model number sab se behtar match deta hai. Pehle Intel tab par sab competitors sync karein.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// =====================================================================
// ADD / EDIT COMPETITOR
// =====================================================================

@Composable
fun RivalEditScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(id == 0L) }
    var orig by remember { mutableStateOf<RivalEntity?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("https://") }
    var platform by rememberSaveable { mutableStateOf(RivalPlatform.AUTO) }
    var adQuery by rememberSaveable { mutableStateOf("") }
    var pageId by rememberSaveable { mutableStateOf("") }
    var enabled by rememberSaveable { mutableStateOf(true) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        if (id > 0) app.intel.getRival(id)?.let { r ->
            orig = r; name = r.name; url = r.homeUrl; platform = r.platform; adQuery = r.adQuery; pageId = r.fbPageId; enabled = r.enabled
        }
        loaded = true
    }
    val palette = listOf(0xFFDC2626, 0xFF2563EB, 0xFF059669, 0xFF9333EA, 0xFFF59E0B, 0xFF0891B2, 0xFFDB2777, 0xFF4B5563)
    Screen(title = if (id == 0L) "Naya competitor" else "Competitor edit", onBack = { nav.popBackStack() }) { pad ->
        if (!loaded) return@Screen
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(name, { name = it }, "Store ka naam", placeholder = "e.g. Japan Electronics")
            Field(url, { url = it }, "Website", keyboard = androidx.compose.ui.text.input.KeyboardType.Uri, placeholder = "https://store.pk")
            Dropdown("Website type", RivalPlatform.all, platform, { platform = it }) {
                when (it) { RivalPlatform.AUTO -> "Auto detect"; RivalPlatform.SHOPIFY -> "Shopify"; RivalPlatform.WOO -> "WooCommerce"; else -> "Manual (sirf ads/browser)" }
            }
            Field(adQuery, { adQuery = it }, "Facebook page naam (Ad Library search)", placeholder = name.ifBlank { "Japan Electronics" })
            Field(pageId, { pageId = it }, "Facebook Page ID (optional, exact ads)", keyboard = androidx.compose.ui.text.input.KeyboardType.Number,
                supporting = "Ad Library mein page kholein — URL mein view_all_page_id=… wala number")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Auto check on", modifier = Modifier.weight(1f)); Switch(enabled, { enabled = it })
            }
            Button(
                onClick = {
                    if (name.isBlank() || url.length < 10) { ctx.toast("Naam aur website likhein"); return@Button }
                    scope.launch {
                        val base = orig ?: RivalEntity(name = name, homeUrl = url, color = palette[(System.currentTimeMillis() % palette.size).toInt()])
                        val changedSite = orig != null && orig!!.homeUrl != url.trim()
                        app.intel.saveRival(base.copy(name = name.trim(), homeUrl = url.trim(), platform = platform, adQuery = adQuery.trim(),
                            fbPageId = pageId.trim(), enabled = enabled, lastSyncAt = if (changedSite) null else base.lastSyncAt))
                        ctx.toast("Save ho gaya — ab Sync dabayein")
                        nav.popBackStack()
                    }
                }, modifier = Modifier.fillMaxWidth()
            ) { Text("Save") }
            if (orig != null) OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth()) { Text("Delete", color = Negative) }
            Text("Shopify aur WooCommerce stores ka poora catalogue automatic parha jata hai. Baqi websites ke liye \"Manual\" rakhein aur Ad Spy / browser istemal karein.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmDelete) {
        AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Delete ${orig?.name}?") },
            text = { Text("Is store ka catalogue, history aur ads bhi delete ho jayenge.") },
            confirmButton = { TextButton(onClick = { orig?.let { r -> scope.launch { app.intel.deleteRival(r); confirmDelete = false; nav.popBackStack() } } }) { Text("Delete", color = Negative) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } })
    }
}

// =====================================================================
// PRODUCT DETAIL → "Competitors" tab
// =====================================================================

@Composable
fun ProductRivalsTab(nav: NavHostController, productId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val linked by remember(productId) { app.intel.linkedTo(productId) }.collectAsState(initial = emptyList())
    val rivals by app.intel.rivals().collectAsState(initial = emptyList())
    var suggestion by remember { mutableStateOf<PriceSuggestion?>(null) }
    LaunchedEffect(linked.map { it.price }) { suggestion = app.intel.suggest(productId) }
    val names = rivals.associate { it.id to it.name }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SCard {
            Text("Competitors par yehi product", style = MaterialTheme.typography.titleMedium)
            if (linked.isEmpty()) {
                Text("Abhi koi link nahi. \"Auto dhoondo\" model number se Japan Electronics, Umar, Bismillah… mein dhoondta hai.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            linked.sortedBy { it.price ?: Long.MAX_VALUE }.forEach { r ->
                Row(Modifier.fillMaxWidth().clickable { nav.navigate(Routes.rivalItem(r.id)) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Thumb(r.imageUrl, 40.dp); WGap(8.dp)
                    Column(Modifier.weight(1f)) {
                        Text(names[r.rivalId].orEmpty(), style = MaterialTheme.typography.labelLarge)
                        Text(r.title, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(money(r.price), fontWeight = FontWeight.Bold)
                        if (!r.available) Text("Out of stock", color = Negative, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Gap(6.dp)
            Wrap {
                Button(onClick = { scope.launch { val n = app.intel.autoLink(productId, 85); ctx.toast(if (n == 0) "Match nahi mila — pehle competitors sync karein ya Price Matrix se link karein" else "$n stores link ho gaye") } }) { Text("Auto dhoondo") }
                OutlinedButton(onClick = { scope.launch { app.repo.getProduct(productId)?.let { nav.navigate(Routes.compare(it.title)) } } }) { Text("Price Matrix") }
            }
        }
        suggestion?.let { s ->
            if (s.marketLow != null) SuggestionBox(s,
                onApply = { price -> scope.launch { app.repo.applyPrice(productId, price); suggestion = app.intel.suggest(productId); ctx.toast("Price update: ${money(price)}") } },
                onPoster = { nav.navigate(Routes.posterFor(productId = productId, rivalProductId = linked.firstOrNull()?.id ?: 0)) })
        }
        OutlinedButton(onClick = { nav.navigate(Routes.posterFor(productId = productId)) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.Palette, null); WGap(6.dp); Text("WhatsApp Status / Marketplace poster")
        }
    }
}
