package com.tayyab.marketplace.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.core.UrlValidator
import com.tayyab.marketplace.data.Platform
import com.tayyab.marketplace.data.Signal
import com.tayyab.marketplace.data.SignalSource
import com.tayyab.marketplace.data.Store
import com.tayyab.marketplace.data.StoreRole
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.Opportunity
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.launch

private fun ago(t: Long?): String {
    if (t == null) return "kabhi nahi"
    val m = (System.currentTimeMillis() - t) / 60_000
    return when { m < 1 -> "abhi"; m < 60 -> "$m min pehle"; m < 1440 -> "${m / 60} ghante pehle"; else -> "${m / 1440} din pehle" }
}

// =====================================================================
// HUNT TAB
// =====================================================================

@Composable
fun HuntScreen(nav: NavHostController, initialQ: String) {
    var keyword by rememberSaveable { mutableStateOf(initialQ) }
    Page("Step 1 • Product Hunt", "Trending + zero investment + profit", onBack = if (initialQ.isNotBlank()) ({ nav.popBackStack(); Unit }) else null) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp).horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("📈 Trends", onClick = { nav.navigate(Routes.huntSub("trends")) })
                GhostButton("📣 FB Ads", onClick = { nav.navigate(Routes.huntSub("ads")) })
                GhostButton("🏬 Suppliers", onClick = { nav.navigate(Routes.huntSub("suppliers")) })
            }
            Gap(10.dp)
            ForYouTab(nav, keyword) { keyword = it }
        }
    }
}

/** Idea sources behind Step 1 (trends, FB ads, supplier database). */
@Composable
fun HuntSubScreen(nav: NavHostController, tab: String) {
    val title = when (tab) { "trends" -> "Trends — kya bik raha hai"; "ads" -> "FB Ads — winning products"; else -> "Supplier database" }
    Page(title, "Step 1 • Product Hunt", onBack = { nav.popBackStack() }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when (tab) {
                "trends" -> TrendsTab(nav) { k -> nav.navigate(Routes.hunt(k)) }
                "ads" -> AdsTab(nav)
                else -> SuppliersList(nav)
            }
        }
    }
}

@Composable
private fun ForYouTab(nav: NavHostController, keyword: String, onKeyword: (String) -> Unit) {
    val app = LocalApp.current
    val count by app.repo.itemCount().collectAsState(initial = 0)
    var q by remember(keyword) { mutableStateOf(keyword) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var list by remember { mutableStateOf<List<Opportunity>?>(null) }
    LaunchedEffect(keyword, count) { list = null; list = app.repo.opportunities(keyword, 120) }
    val shown = list.orEmpty().filter {
        when (filter) {
            "safe" -> it.zeroRisk
            "profit" -> it.profit >= 200_000
            "sale" -> it.item.discountPct >= 5
            "ads" -> it.adCount > 0
            else -> true
        }
    }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Keyword: heater, air fryer, LED…") }, leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Gold) },
                trailingIcon = if (q.isNotBlank()) { { IconButton(onClick = { q = ""; onKeyword("") }) { Icon(Icons.Outlined.Close, null) } } } else null,
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onKeyword(q.trim()) }),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Line, focusedContainerColor = Card, unfocusedContainerColor = Card))
        }
        item { ChipRow(listOf("all" to "Sab", "safe" to "✓ Zero-risk", "profit" to "Profit 2k+", "sale" to "Supplier sale", "ads" to "FB ads chal rahe"), filter) { filter = it } }
        when {
            list == null -> item { Column(Modifier.fillMaxWidth().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = Gold); Gap(8.dp); Text("$count products analyse ho rahe hain…", color = Muted) } }
            shown.isEmpty() -> item {
                Empty(if (count == 0) "Supplier database khali hai" else "Is filter mein kuch nahi",
                    if (count == 0) "Home par \"Market scan karo\" dabayein ya Suppliers tab se Sync karein." else "Filter / keyword badal kar dekhein.", Icons.Outlined.TravelExplore)
            }
            else -> {
                item { Text("${shown.size} products • score = demand + profit + competition + supplier + ads/season", color = Muted, style = MaterialTheme.typography.labelSmall) }
                items(shown, key = { it.item.id }) { o -> OppCard(o, onOpen = { nav.navigate(Routes.opportunity(o.item.id)) }) }
            }
        }
    }
}

@Composable
fun OppCard(o: Opportunity, onOpen: () -> Unit) {
    Glass(onClick = onOpen, highlight = o.score >= 75) {
        Row {
            Thumb(o.item.imageUrl, 86.dp)
            WGap(12.dp)
            Column(Modifier.weight(1f)) {
                Text(o.item.title, color = Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${o.item.storeName} se • ${if (o.item.available) "stock ✓" else "out"}", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(4.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(money(o.item.price), color = Muted, style = MaterialTheme.typography.labelMedium)
                    Text("  →  ", color = Muted)
                    Text(money(o.price), color = Gold2, style = MaterialTheme.typography.titleSmall)
                }
                Text("Profit ${money(o.profit)} / sale", color = if (o.profit >= 0) Green else Red, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            ScoreRing(o.score, 56.dp, o.grade)
        }
        if (o.demandWhy.isNotEmpty()) {
            Gap(8.dp)
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { o.demandWhy.forEach { Tag(it, Blue) } }
        }
        Gap(6.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (o.zeroRisk) Tag("✓ Zero-risk", Green) else Tag("⚠ ${o.checks.count { !it.ok }} risk", Amber)
            if (o.salesForGoal < 10_000) Tag("${o.salesForGoal} sales = \$ target", Gold)
            if (o.market.isNotEmpty()) Tag("${o.market.size + 1} stores", Violet)
        }
    }
}

// ---------------- trends ----------------

@Composable
private fun TrendsTab(nav: NavHostController, onHunt: (String) -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val signals by app.repo.signals().collectAsState(initial = emptyList())
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var src by rememberSaveable { mutableStateOf("") }
    var newKey by remember { mutableStateOf("") }
    val shown = signals.filter { src.isBlank() || it.source == src }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line)
            else GoldButton("Trends refresh (Google Trends + search + season)", Modifier.fillMaxWidth(), Icons.Outlined.Refresh) {
                busy = true
                scope.launch {
                    val r = app.repo.refreshTrends()
                    msg = "Google Trends: ${r.googleTrends} • Search intent: ${r.searches} • Season: ${r.season}" + (r.error?.let { "\n$it" } ?: "")
                    busy = false
                }
            }
            msg?.let { Text(it, color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp)) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(newKey, { newKey = it }, "Apna keyword add karein", Modifier.weight(1f))
                WGap(8.dp)
                GhostButton("Add", icon = Icons.Outlined.Add) { val k = newKey; newKey = ""; scope.launch { app.repo.addKeyword(k); ctx.toast("Add ho gaya") } }
            }
        }
        item {
            ChipRow(listOf("" to "Sab", SignalSource.GOOGLE_SEARCH to "Google search", SignalSource.GOOGLE_TRENDS to "Google Trends",
                SignalSource.SEASON to "Season", SignalSource.FB_ADS to "FB Ads", SignalSource.MY_KEYWORD to "Mere"), src) { src = it }
        }
        if (shown.isEmpty()) item { Empty("Trends abhi load nahi hue", "Upar \"Trends refresh\" dabayein.", Icons.Outlined.TrendingUp) }
        items(shown, key = { it.id }) { sg -> SignalCard(sg, onHunt = { onHunt(sg.keyword) }, onAds = { nav.navigate(Routes.adSpy(sg.keyword)) },
            onOpen = { if (sg.url.isNotBlank()) ctx.openUrl(sg.url) }, onDelete = { scope.launch { app.repo.deleteSignal(sg.id) } }) }
    }
}

@Composable
private fun SignalCard(sg: Signal, onHunt: () -> Unit, onAds: () -> Unit, onOpen: () -> Unit, onDelete: () -> Unit) {
    Glass(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(sg.keyword, color = Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Tag(SignalSource.label(sg.source), when (sg.source) { SignalSource.GOOGLE_TRENDS -> Blue; SignalSource.SEASON -> Amber; SignalSource.FB_ADS -> Violet; else -> Gold })
            }
            ScoreRing(sg.score, 44.dp)
        }
        if (sg.detail.isNotBlank()) Text(sg.detail, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Gap(8.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GhostButton("Products", icon = Icons.Outlined.TravelExplore, onClick = onHunt)
            GhostButton("FB Ads", icon = Icons.Outlined.Campaign, onClick = onAds)
            if (sg.url.isNotBlank()) IconButton(onClick = onOpen) { Icon(Icons.Outlined.OpenInNew, null, tint = Muted) }
            if (sg.source == SignalSource.MY_KEYWORD) IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, null, tint = Muted) }
        }
    }
}

// ---------------- ads tab ----------------

@Composable
private fun AdsTab(nav: NavHostController) {
    val app = LocalApp.current
    val stores by app.repo.stores().collectAsState(initial = emptyList())
    val ads by app.repo.ads().collectAsState(initial = emptyList())
    val s by app.settings.state.collectAsState()
    var q by remember { mutableStateOf("") }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Hero {
                Text("FB Ad Library — winning products", color = Ink, style = MaterialTheme.typography.titleMedium)
                Text("Jo ad 7+ din se chal raha hai, wo bik raha hai — warna advertiser band kar deta. App har ad ke din ginta hai aur model number se supplier price match karta hai.",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Field(q, { q = it }, "Product keyword (Pakistan ads)", Modifier.weight(1f))
                    WGap(8.dp)
                    GoldButton("Kholo") { if (q.isNotBlank()) nav.navigate(Routes.adSpy(q.trim())) }
                }
            }
        }
        item { Section("Jaldi search") }
        item {
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.seedList.take(10).forEach { k -> GhostButton(k) { nav.navigate(Routes.adSpy(k)) } }
            }
        }
        item { Section("Competitors ke ads") }
        items(stores.filter { it.isCompetitor && it.enabled }, key = { it.id }) { st ->
            Glass(padding = 12.dp, onClick = { nav.navigate(Routes.adSpy(st.adQuery.ifBlank { st.name }, st.id)) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).clip(CircleShape).background(Color(st.color.toInt()).copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                        Text(st.name.take(1), color = Color(st.color.toInt()), fontWeight = FontWeight.Bold)
                    }
                    WGap(10.dp)
                    Text(st.name, color = Ink, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
            }
        }
        item { Section("Saved ads (${ads.size})", "Sab dekho") { nav.navigate(Routes.ADS) } }
        items(ads.sortedByDescending { it.daysRunning }.take(5), key = { it.id }) { a ->
            Glass(padding = 10.dp, onClick = { nav.navigate(Routes.ADS) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(a.imageUrl, 52.dp); WGap(10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(a.text.lineSequence().firstOrNull().orEmpty(), color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(a.query.ifBlank { a.page }, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Tag("${a.daysRunning} din", if (a.daysRunning >= 7) Green else Gold)
                }
            }
        }
    }
}

// ---------------- suppliers ----------------

@Composable
private fun SuppliersList(nav: NavHostController) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val stores by app.repo.stores().collectAsState(initial = emptyList())
    val count by app.repo.itemCount().collectAsState(initial = 0)
    var busy by remember { mutableStateOf<String?>(null) }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Hero {
                Text("Supplier database", color = Ink, style = MaterialTheme.typography.titleMedium)
                Text("$count products • ${stores.count { it.enabled }} active stores. Customer order kare → aap supplier se khareedein → deliver. Koi stock nahi, koi investment nahi.",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(10.dp)
                if (busy != null) { Text(busy.orEmpty(), color = Gold2, style = MaterialTheme.typography.labelSmall); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton("Sab sync", Modifier.weight(1f), Icons.Outlined.Sync) { scope.launch { busy = "…"; app.repo.syncAll { busy = it }; busy = null } }
                    GhostButton("Store add", Modifier.weight(1f), Icons.Outlined.Add) { nav.navigate(Routes.supplier(0)) }
                }
            }
        }
        items(stores, key = { it.id }) { st -> StoreCard(st, nav) { scope.launch { busy = st.name; app.repo.sync(st) { p, n -> busy = "${st.name}: page $p • $n" }; busy = null } } }
    }
}

@Composable
private fun StoreCard(st: Store, nav: NavHostController, onSync: () -> Unit) {
    val col = Color(st.color.toInt())
    Glass(padding = 12.dp, onClick = { nav.navigate(Routes.catalog(st.id)) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(col.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) { Text(st.name.take(1), color = col, fontWeight = FontWeight.Bold) }
            WGap(10.dp)
            Column(Modifier.weight(1f)) {
                Text(st.name, color = if (st.enabled) Ink else Muted, style = MaterialTheme.typography.titleSmall)
                Text("${UrlValidator.host(st.homeUrl)} • ${StoreRole.label(st.role)} • ${st.productCount} products • ${ago(st.lastSyncAt)}",
                    color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!st.enabled) Tag("Off", Muted)
            IconButton(onClick = { nav.navigate(Routes.supplier(st.id)) }) { Icon(Icons.Outlined.Edit, null, tint = Muted) }
        }
        if (st.lastError.isNotBlank()) Text(st.lastError, color = Amber, style = MaterialTheme.typography.labelSmall, maxLines = 3)
        if (st.enabled && st.platform != Platform.MANUAL) {
            Gap(6.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Catalogue", Modifier.weight(1f)) { nav.navigate(Routes.catalog(st.id)) }
                GhostButton("Sync", Modifier.weight(1f), onClick = onSync)
            }
        }
    }
}

@Composable
fun SuppliersScreen(nav: NavHostController) {
    Page("Supplier database", onBack = { nav.popBackStack() }) { pad -> Box(Modifier.padding(pad)) { SuppliersList(nav) } }
}

@Composable
fun SupplierEditScreen(nav: NavHostController, id: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var orig by remember { mutableStateOf<Store?>(null) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var platform by remember { mutableStateOf(Platform.AUTO) }
    var role by remember { mutableStateOf(StoreRole.BOTH) }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var adQ by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(true) }
    LaunchedEffect(id) {
        if (id > 0) app.repo.getStore(id)?.let { s -> orig = s; name = s.name; url = s.homeUrl; platform = s.platform; role = s.role; phone = s.phone; city = s.city; adQ = s.adQuery; enabled = s.enabled }
    }
    Page(if (id == 0L) "Naya supplier / store" else "Store edit", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Field(name, { name = it }, "Naam")
            Field(url, { url = it }, "Website", keyboard = androidx.compose.ui.text.input.KeyboardType.Uri)
            Text("Kirdaar", color = Muted, style = MaterialTheme.typography.labelMedium)
            ChipRow(StoreRole.all.map { it to StoreRole.label(it) }, role) { role = it }
            Text("Website type", color = Muted, style = MaterialTheme.typography.labelMedium)
            ChipRow(Platform.all.map { it to Platform.label(it) }, platform) { platform = it }
            Field(phone, { phone = it }, "Supplier phone / WhatsApp", keyboard = androidx.compose.ui.text.input.KeyboardType.Phone)
            Field(city, { city = it }, "Sheher")
            Field(adQ, { adQ = it }, "Facebook page naam (ads ke liye)")
            Row(verticalAlignment = Alignment.CenterVertically) { Text("Active", color = Ink, modifier = Modifier.weight(1f)); Switch(enabled, { enabled = it }, colors = SwitchDefaults.colors(checkedTrackColor = Gold)) }
            GoldButton("Save", Modifier.fillMaxWidth()) {
                if (name.isBlank() || url.length < 10) { ctx.toast("Naam aur website likhein"); return@GoldButton }
                scope.launch {
                    val base = orig ?: Store(name = name, homeUrl = url)
                    app.repo.saveStore(base.copy(name = name.trim(), homeUrl = url.trim(), platform = platform, role = role, phone = phone.trim(), city = city.trim(),
                        adQuery = adQ.trim(), enabled = enabled, lastSyncAt = if (orig != null && orig!!.homeUrl != url.trim()) null else base.lastSyncAt))
                    nav.popBackStack()
                }
            }
            orig?.let { o -> GhostButton("Delete store", Modifier.fillMaxWidth()) { scope.launch { app.repo.deleteStore(o); nav.popBackStack() } } }
            Text("Shopify aur WooCommerce websites ka poora catalogue khud parha jata hai. Wholesale contacts ke liye \"Manual\" rakhein.", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun CatalogScreen(nav: NavHostController, storeId: Long, initialQ: String) {
    val app = LocalApp.current
    val store by remember { app.repo.store(storeId) }.collectAsState(initial = null)
    var q by remember { mutableStateOf(initialQ) }
    var sort by remember { mutableStateOf("new") }
    val rows by remember(q) { app.repo.items(storeId, q, 600) }.collectAsState(initial = emptyList())
    val shown = when (sort) {
        "low" -> rows.sortedBy { it.price ?: Long.MAX_VALUE }
        "off" -> rows.sortedByDescending { it.discountPct }
        else -> rows
    }
    Page(store?.name ?: "Catalogue", "${rows.size} products", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Field(q, { q = it }, "Search (naam / model)") }
            item { ChipRow(listOf("new" to "Taaza", "low" to "Sasta pehle", "off" to "Zyada discount"), sort) { sort = it } }
            items(shown, key = { it.id }) { r ->
                Glass(padding = 10.dp, onClick = { nav.navigate(Routes.opportunity(r.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumb(r.imageUrl, 58.dp); WGap(10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(r.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(money(r.price), color = Gold2, style = MaterialTheme.typography.titleSmall)
                                if (r.discountPct > 0) { WGap(6.dp); Text(money(r.oldPrice), color = Muted, textDecoration = TextDecoration.LineThrough, style = MaterialTheme.typography.labelSmall); WGap(4.dp); Tag("-${r.discountPct}%", Green) }
                            }
                            if (!r.available) Tag("Out of stock", Red)
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// PRICE LAB (one opportunity)
// =====================================================================

@Composable
fun OpportunityScreen(nav: NavHostController, itemId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var o by remember { mutableStateOf<Opportunity?>(null) }
    var loading by remember { mutableStateOf(true) }
    var priceTxt by remember { mutableStateOf("") }
    var costTxt by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(itemId, s) {
        val r = app.repo.opportunityFor(itemId)
        o = r; loading = false
        if (r != null) { if (priceTxt.isBlank()) priceTxt = Money.toEditText(r.price); if (costTxt.isBlank()) costTxt = Money.toEditText(r.item.price) }
    }
    Page("Step 1 • Product check", o?.item?.storeName, onBack = { nav.popBackStack() }) { pad ->
        val op = o
        if (op == null) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { if (loading) CircularProgressIndicator(color = Gold) else Text("Product nahi mila", color = Muted) }
            return@Page
        }
        val cost = parseMoney(costTxt) ?: op.item.price ?: 0
        val price = parseMoney(priceTxt) ?: op.price
        val cm = CostModel.of(cost, s)
        val profit = Pricing.profitAt(price, cm)
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // header
            Glass {
                Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
                    AsyncImage(op.item.imageUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
                }
                Gap(10.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(op.item.title, color = Ink, style = MaterialTheme.typography.titleMedium)
                        Text("Supplier: ${op.item.storeName} • ${if (op.item.available) "stock mein" else "out of stock"}", color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    ScoreRing(op.score, 64.dp, op.grade)
                }
                Gap(8.dp)
                op.parts.forEach { (k, v) ->
                    val max = when (k) { "Demand" -> 35; "Profit" -> 30; "Competition" -> 15; else -> 10 }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                        Text(k, color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(90.dp))
                        Bar(v.toFloat() / max, Modifier.weight(1f))
                        Text(" $v/$max", color = Ink, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (op.demandWhy.isNotEmpty()) { Gap(6.dp); op.demandWhy.forEach { Text("• $it", color = Blue, style = MaterialTheme.typography.labelSmall) } }
            }
            // comparison
            Section("Market comparison")
            Glass {
                val rows = (listOf(op.item) + op.market).sortedBy { it.price ?: Long.MAX_VALUE }
                val low = rows.firstOrNull { it.available }?.id
                rows.forEach { r ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (r.id == low) Green.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { ctx.openUrl(r.url) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.storeName + if (r.id == op.item.id) "  (supplier)" else "", color = Ink, style = MaterialTheme.typography.labelLarge)
                            Text(r.title, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(r.price), color = if (r.id == low) Green else Ink, fontWeight = FontWeight.Bold)
                            if (!r.available) Text("out", color = Red, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Gold.copy(alpha = 0.12f)).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Aap (Mini Store)", color = Gold2, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Text(money(price), color = Gold2, fontWeight = FontWeight.Bold)
                }
                Gap(6.dp)
                Text(op.plan.note, color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            // pricing
            Section("Meri price")
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                op.plan.options.forEach { po ->
                    val sel = po.price == price
                    Column(Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(if (sel) Gold.copy(alpha = 0.18f) else Card)
                        .border(1.dp, if (sel) Gold else Line, RoundedCornerShape(16.dp)).clickable { priceTxt = Money.toEditText(po.price) }.padding(10.dp)) {
                        Text(po.label, color = if (sel) Gold2 else Muted, style = MaterialTheme.typography.labelSmall)
                        Text(money(po.price), color = Ink, style = MaterialTheme.typography.titleMedium)
                        Text("+${money(po.profit)}", color = if (po.profit >= 0) Green else Red, style = MaterialTheme.typography.labelMedium)
                        Text(po.note, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(costTxt, { costTxt = it }, "Supplier cost", Modifier.weight(1f))
                MoneyField(priceTxt, { priceTxt = it }, "Bechne ki price", Modifier.weight(1f))
            }
            Glass {
                KV("Supplier cost", money(cost))
                KV("Delivery", money(s.deliveryCost))
                KV("Packing", money(s.packaging))
                KV("COD fee (${s.codFeeBp / 100.0}%)", money(Pricing.pct(price, s.codFeeBp)))
                KV("Return risk provision", money(Pricing.returnProvision(cm)))
                HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 6.dp))
                KV("Mera profit / sale", money(profit), if (profit >= s.minProfit) Green else if (profit > 0) Amber else Red, true)
                val need = Goal.salesNeeded(s.targetPkrPaisa, profit)
                if (profit > 0) KV("\$${s.targetUsd} target ke liye", "$need sales / mahina (${"%.1f".format(Goal.perDay(need, s.workDays))} / din)", Gold2)
            }
            // risk
            Section("Zero-risk check")
            Glass {
                op.checks.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                        Icon(if (c.ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline, null, tint = if (c.ok) Green else Amber, modifier = Modifier.size(18.dp))
                        WGap(8.dp)
                        Column {
                            Text(c.label, color = Ink, style = MaterialTheme.typography.bodySmall)
                            if (!c.ok && c.hint.isNotBlank()) Text(c.hint, color = Muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Gap(4.dp)
                Text("Tareeqa: pehle listing → customer confirm (number + address) → supplier se khareed → courier. Mehngi cheez par advance zaroor lein.",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            GoldButton(if (busy) "Tayyar ho raha hai…" else "Ye product chuno → Step 2", Modifier.fillMaxWidth(), Icons.Outlined.ArrowForward, enabled = !busy) {
                busy = true
                scope.launch {
                    val id = app.repo.createListing(op.copy(plan = op.plan.copy(recommended = op.plan.recommended.copy(price = price, profit = profit))))
                    busy = false
                    ctx.toast("Step 2: price aur description pakki karein")
                    nav.navigate(Routes.journey(id, 2))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("FB ads check", Modifier.weight(1f), Icons.Outlined.Campaign) { nav.navigate(Routes.adSpy(op.item.modelKey.split(' ').firstOrNull()?.ifBlank { null } ?: op.item.title.take(40))) }
                GhostButton("Supplier page", Modifier.weight(1f), Icons.Outlined.OpenInNew) { ctx.openUrl(op.item.url) }
            }
        }
    }
}
