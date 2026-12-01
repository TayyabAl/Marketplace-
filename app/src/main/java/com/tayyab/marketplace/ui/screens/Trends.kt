package com.tayyab.marketplace.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.core.Dates
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.SignalSource
import com.tayyab.marketplace.data.StoreRole
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.PricePoint
import com.tayyab.marketplace.engine.PriceTrend
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.engine.SeoReport
import com.tayyab.marketplace.engine.TrendGroup
import com.tayyab.marketplace.engine.TrendLibrary
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.launch

private val REGIONS = listOf("PK" to "Pakistan", "US" to "USA", "GB" to "UK", "AE" to "UAE", "SA" to "Saudi", "" to "Duniya")
private val RANGES = listOf("now 7-d" to "7 din", "today 1-m" to "1 mahina", "today 3-m" to "3 mahine", "today 12-m" to "12 mahine", "today 5-y" to "5 saal")

// =====================================================================
// TRENDS TAB
// =====================================================================

@Composable
fun TrendsScreen(nav: NavHostController, initialQ: String, showBack: Boolean = false) {
    var seg by rememberSaveable { mutableStateOf("lib") }
    Page("Trends", "Trend Library • Google Trends • Meta Ads", onBack = if (showBack) ({ nav.popBackStack(); Unit }) else null) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Card2).padding(4.dp)) {
                listOf("lib" to "Library", "google" to "Google", "meta" to "Meta Ads").forEach { (k, l) ->
                    val sel = seg == k
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (sel) Card else Card2).then(if (sel) Modifier.border(1.dp, Brass, RoundedCornerShape(11.dp)) else Modifier)
                        .clickable { seg = k }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                        Text(l, color = if (sel) Gold else Muted, style = MaterialTheme.typography.labelLarge, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
            when (seg) {
                "google" -> GoogleTab(nav)
                "meta" -> MetaTab(nav)
                else -> LibraryTab(nav, initialQ)
            }
        }
    }
}

@Composable
private fun LibraryTab(nav: NavHostController, initialQ: String) {
    val app = LocalApp.current
    val count by app.repo.itemCount().collectAsState(initial = 0)
    var q by rememberSaveable { mutableStateOf(initialQ) }
    var applied by rememberSaveable { mutableStateOf(initialQ) }
    var filter by rememberSaveable { mutableStateOf("all") }
    var list by remember { mutableStateOf<List<TrendGroup>?>(null) }
    LaunchedEffect(applied, count) { list = null; list = app.repo.trendLibrary(applied) }
    val shown = list.orEmpty().filter {
        when (filter) {
            "hot" -> it.demand >= 50
            "multi" -> it.stores >= 2
            "sale" -> it.maxDiscount >= 5
            "drop" -> it.changeBp < 0
            "stock" -> it.inStock > 0
            else -> true
        }
    }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Product / model / SKU", maxLines = 1) }, leadingIcon = { Icon(Icons.Outlined.Search, null, tint = Gold) },
                trailingIcon = { TextButton(onClick = { applied = q.trim() }) { Text("Dhoondo", color = Gold) } },
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { applied = q.trim() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Line, focusedContainerColor = Card, unfocusedContainerColor = Card, focusedTextColor = Ink, unfocusedTextColor = Ink))
        }
        item { ChipRow(listOf("all" to "Sab", "hot" to "🔥 Hot", "multi" to "Kai stores", "drop" to "Price gira", "sale" to "Sale", "stock" to "Stock mein"), filter) { filter = it } }
        when {
            list == null -> item { Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Gold) } }
            shown.isEmpty() -> item {
                Empty(if (count == 0) "Library khali hai" else "Kuch nahi mila", if (count == 0) "Home par \"Market scan\" dabayein — suppliers aur competitors ke tamam products yahan aa jayenge." else "Doosra lafz ya filter try karein.", Icons.Outlined.TravelExplore)
            }
            else -> {
                item { Text("${shown.size} products • har product ki saari stores, price history aur demand", color = Muted, style = MaterialTheme.typography.labelSmall) }
                items(shown.take(400), key = { it.key }) { g -> TrendCard(g) { nav.navigate(Routes.trend(g.key)) } }
            }
        }
    }
}

@Composable
fun TrendCard(g: TrendGroup, onClick: () -> Unit) {
    Glass(onClick = onClick, padding = 12.dp, highlight = g.demand >= 60) {
        Row {
            Thumb(g.image, 78.dp)
            WGap(12.dp)
            Column(Modifier.weight(1f)) {
                Text(g.title, color = Ink, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(g.brand, g.model, g.sku.takeIf { it.isNotBlank() }?.let { "SKU $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" • "),
                    color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Gap(4.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(money(g.low?.price), color = Gold, style = MaterialTheme.typography.titleMedium)
                    WGap(6.dp)
                    Text(g.low?.storeName.orEmpty(), color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        Gap(8.dp)
        Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (g.demand > 0) Tag("🔥 Demand ${g.demand}", if (g.demand >= 60) Red else Amber)
            Tag(if (g.stores > 1) "${g.stores} stores mein" else "Sirf ${g.low?.storeName ?: g.offers.first().storeName}", Gold)
            Tag(if (g.inStock > 0) "Stock ✓ ${g.inStock}" else "Out of stock", if (g.inStock > 0) Green else Red)
            if (g.changeBp != 0L) Tag((if (g.changeBp < 0) "▼ " else "▲ ") + "%.1f%%".format(kotlin.math.abs(g.changeBp) / 100.0), if (g.changeBp < 0) Green else Red)
            if (g.maxDiscount > 0) Tag("Sale -${g.maxDiscount}%", Violet)
        }
    }
}

@Composable
private fun GoogleTab(nav: NavHostController) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val signals by app.repo.signals().collectAsState(initial = emptyList())
    var kw by rememberSaveable { mutableStateOf(s.seedList.firstOrNull().orEmpty()) }
    var geo by rememberSaveable { mutableStateOf("PK") }
    var range by rememberSaveable { mutableStateOf("today 12-m") }
    var busy by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Hero {
                Text("Google Trends — app ke andar", color = Ink, style = MaterialTheme.typography.titleMedium)
                Text("Dekhein ke log kab is product ko sab se zyada dhoondte hain — graph mein high / low mahine nazar aayenge.", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(10.dp)
                Field(kw, { kw = it }, "Product keyword (air fryer, room heater…)")
                Gap(8.dp)
                ChipRow(REGIONS, geo) { geo = it }
                Gap(6.dp)
                ChipRow(RANGES, range) { range = it }
                Gap(10.dp)
                GoldButton("Google Trends dekho", Modifier.fillMaxWidth(), Icons.Outlined.QueryStats) { if (kw.isNotBlank()) nav.navigate(Routes.googleTrends(kw.trim(), geo, range)) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Section("Abhi kya trend kar raha hai")
                Spacer(Modifier.weight(1f))
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Gold, strokeWidth = 2.dp)
                else TextButton(onClick = { busy = true; scope.launch { app.repo.refreshTrends(); busy = false } }) { Text("Refresh", color = Gold) }
            }
        }
        val groups = listOf(SignalSource.GOOGLE_SEARCH to "Google par log kya dhoond rahe (buying intent)", SignalSource.SEASON to "Is mausam mein bikne wale", SignalSource.GOOGLE_TRENDS to "Pakistan trending now (Google)")
        groups.forEach { (src, title) ->
            val list = signals.filter { it.source == src }.sortedByDescending { it.score }.take(if (src == SignalSource.GOOGLE_TRENDS) 15 else 12)
            if (list.isNotEmpty()) {
                item { Text(title, color = Gold2, style = MaterialTheme.typography.titleSmall) }
                items(list, key = { it.id }) { sg ->
                    Glass(padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(sg.keyword, color = Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (sg.detail.isNotBlank()) Text(sg.detail, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            ScoreRing(sg.score, 42.dp)
                        }
                        Gap(8.dp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GhostButton("Graph", Modifier.weight(1f), Icons.Outlined.QueryStats) { nav.navigate(Routes.googleTrends(sg.keyword, geo, range)) }
                            GhostButton("Library", Modifier.weight(1f), Icons.Outlined.TravelExplore) { nav.navigate(Routes.trends(sg.keyword)) }
                            GhostButton("Ads", Modifier.weight(1f), Icons.Outlined.Campaign) { nav.navigate(Routes.adSpy(sg.keyword)) }
                        }
                    }
                }
            }
        }
        if (signals.isEmpty()) item { Empty("Trends load nahi hue", "Upar \"Refresh\" dabayein (internet on rakhein).", Icons.Outlined.QueryStats) }
    }
}

@Composable
private fun MetaTab(nav: NavHostController) {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    val stores by app.repo.stores().collectAsState(initial = emptyList())
    val ads by app.repo.ads().collectAsState(initial = emptyList())
    var kw by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf("PK") }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Hero {
                Text("Meta Ad Library — app ke andar", color = Ink, style = MaterialTheme.typography.titleMedium)
                Text("Jo ad 7+ din se chal raha hai wo bik raha hai. \"Auto scan\" ads save karta hai, din ginta hai aur model se supplier price match karta hai.", color = Muted, style = MaterialTheme.typography.labelSmall)
                Gap(10.dp)
                Field(kw, { kw = it }, "Product keyword")
                Gap(8.dp)
                ChipRow(listOf("PK" to "Pakistan", "US" to "USA", "GB" to "UK", "AE" to "UAE", "SA" to "Saudi"), country) { country = it }
                Gap(10.dp)
                GoldButton("Ads dekho", Modifier.fillMaxWidth(), Icons.Outlined.Campaign) { if (kw.isNotBlank()) nav.navigate(Routes.adSpy(kw.trim(), country)) }
            }
        }
        item { Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { s.seedList.take(10).forEach { k -> GhostButton(k) { nav.navigate(Routes.adSpy(k, country)) } } } }
        item { Section("Competitors ke ads") }
        item {
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                stores.filter { it.isCompetitor && it.enabled }.forEach { st -> GhostButton(st.name, icon = Icons.Outlined.Storefront) { nav.navigate(Routes.adSpy(st.adQuery.ifBlank { st.name }, "PK", st.id)) } }
            }
        }
        item { Section("Winning ads (${ads.size} saved)", "Sab") { nav.navigate(Routes.ADS) } }
        items(ads.sortedByDescending { it.daysRunning }.take(8), key = { it.id }) { a ->
            Glass(padding = 10.dp, onClick = { nav.navigate(Routes.ADS) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(a.imageUrl, 54.dp); WGap(10.dp)
                    Column(Modifier.weight(1f)) {
                        Text(a.text.lineSequence().firstOrNull().orEmpty(), color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(a.page.ifBlank { a.query }, color = Muted, style = MaterialTheme.typography.labelSmall)
                    }
                    Tag("${a.daysRunning} din", if (a.daysRunning >= 7) Green else Gold)
                }
            }
        }
    }
}

// =====================================================================
// ONE PRODUCT — full intelligence
// =====================================================================

@Composable
fun TrendDetailScreen(nav: NavHostController, key: String) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var data by remember { mutableStateOf<Pair<TrendGroup, PriceTrend>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var seo by remember { mutableStateOf<SeoReport?>(null) }
    var seoBusy by remember { mutableStateOf(false) }
    var kw by remember { mutableStateOf("") }
    var profitTxt by remember { mutableStateOf(Money.toEditText(s.minProfit * 2)) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(key) { data = app.repo.trendGroup(key); loading = false; data?.first?.let { kw = it.keyword } }
    val d = data
    Page("Product report", d?.first?.brand, onBack = { nav.popBackStack() }) { pad ->
        if (d == null) { Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { if (loading) CircularProgressIndicator(color = Gold) else Text("Nahi mila", color = Muted) }; return@Page }
        val (g, trend) = d
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // ---- header ----
            Glass {
                Box(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
                    AsyncImage(g.image, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
                }
                Gap(10.dp)
                Text(g.title, color = Ink, style = MaterialTheme.typography.titleMedium)
                Gap(4.dp)
                Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (g.brand.isNotBlank()) Tag(g.brand, Gold)
                    if (g.model.isNotBlank()) Tag("Model ${g.model}", Gold2)
                    if (g.sku.isNotBlank()) Tag("SKU ${g.sku}", Violet)
                    if (g.category.isNotBlank()) Tag(g.category, Muted)
                }
                if (g.demand > 0) {
                    Gap(8.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScoreRing(g.demand, 48.dp, "demand")
                        WGap(10.dp)
                        Column { g.why.forEach { Text("• $it", color = Muted, style = MaterialTheme.typography.labelSmall) } }
                    }
                }
            }

            // ---- price trend ----
            Section("Price trend")
            Glass {
                Row {
                    MiniKv("Sab se sasta abhi", money(g.low?.price), g.low?.storeName.orEmpty(), Green, Modifier.weight(1f))
                    MiniKv("Sab se mehnga", money(g.high?.price), g.high?.storeName.orEmpty(), Red, Modifier.weight(1f))
                }
                if (trend.points.size >= 2) {
                    Gap(10.dp)
                    PriceChart(trend.points)
                    Gap(6.dp)
                    trend.high?.let { KV("Sab se zyada kab", "${money(it.price)} • ${Dates.format(it.at)}", Red) }
                    trend.low?.let { KV("Sab se kam kab", "${money(it.price)} • ${Dates.format(it.at)}", Green) }
                    trend.change30Bp?.let { KV("30 din mein", (if (it <= 0) "▼ " else "▲ ") + "%.1f%%".format(kotlin.math.abs(it) / 100.0), if (it <= 0) Green else Red, true) }
                } else Text("History har sync ke saath banti hai — kuch din mein graph aa jayega.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }

            // ---- who sells it ----
            Section("Kis kis ke paas hai (${g.offers.size})")
            Glass(padding = 10.dp) {
                g.offers.forEach { r ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (r.id == g.low?.id) Green.copy(alpha = 0.08f) else Color.Transparent).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(r.storeName, color = Ink, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                WGap(6.dp)
                                Tag(if (r.role == StoreRole.COMPETITOR) "Competitor" else if (r.role == StoreRole.SUPPLIER) "Supplier" else "Supplier + Comp.", if (r.role == StoreRole.COMPETITOR) Red else Green)
                            }
                            Text(listOfNotNull(if (r.available) "Stock ✓" else "Out of stock", r.sku.takeIf { it.isNotBlank() }?.let { "SKU $it" }, r.lastChangedAt?.let { "badli ${Dates.format(it)}" }).joinToString(" • "),
                                color = if (r.available) Muted else Red, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(money(r.price), color = if (r.id == g.low?.id) Green else Ink, fontWeight = FontWeight.Bold)
                            if (r.discountPct > 0) Text(money(r.oldPrice), color = Muted, textDecoration = TextDecoration.LineThrough, style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { ctx.openUrl(r.url) }) { Icon(Icons.Outlined.OpenInNew, "Page", tint = Gold) }
                    }
                }
            }

            // ---- demand tools ----
            Section("Demand check")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Google Trends", Modifier.weight(1f), Icons.Outlined.QueryStats) { nav.navigate(Routes.googleTrends(kw.ifBlank { g.keyword })) }
                GhostButton("Meta Ads", Modifier.weight(1f), Icons.Outlined.Campaign) { nav.navigate(Routes.adSpy(g.model.ifBlank { kw })) }
            }

            // ---- SEO ----
            Section("SEO — Google par kab dikhta hai")
            Glass {
                Field(kw, { kw = it }, "Search keyword")
                Gap(8.dp)
                if (seoBusy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Card2)
                else GhostButton(if (seo == null) "SEO check karo" else "Dobara check", Modifier.fillMaxWidth(), Icons.Outlined.ManageSearch) {
                    seoBusy = true; scope.launch { seo = app.repo.seo(kw, g.brand); seoBusy = false }
                }
                seo?.let { r ->
                    Gap(10.dp)
                    Text("Google mein type karne par:", color = Ink, style = MaterialTheme.typography.labelLarge)
                    r.visibility.forEach { (typed, pos) ->
                        KV("\"$typed…\"", if (pos > 0) "#$pos suggestion ✓" else "nahi dikhta", if (pos in 1..3) Green else if (pos > 0) Amber else Muted)
                    }
                    Gap(8.dp)
                    Text("Log ye bhi dhoondte hain (tap = copy):", color = Ink, style = MaterialTheme.typography.labelLarge)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        r.related.forEach { k -> Box(Modifier.clickable { ctx.copy("Keyword", k) }) { Tag(k, Gold) } }
                    }
                    Gap(8.dp)
                    KV("Title idea", "")
                    Text(r.titleIdea, color = Gold2, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.clickable { ctx.copy("Title", r.titleIdea) })
                    Gap(8.dp)
                    Text("Kin pages par hai — khud dekhein:", color = Ink, style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { r.searchLinks.forEach { (n, u) -> GhostButton(n) { ctx.openUrl(u) } } }
                }
            }

            // ---- select ----
            Section("Ye bechna hai?")
            val src = g.offers.firstOrNull { it.available && it.price != null && it.role != StoreRole.COMPETITOR }
            Glass(highlight = true) {
                if (src == null) Text("Kisi supplier ke paas stock nahi — abhi ye product na lein.", color = Red, style = MaterialTheme.typography.bodySmall)
                else {
                    val profit = parseMoney(profitTxt) ?: s.minProfit
                    val cm = CostModel.of(src.price!!, s)
                    val final = Pricing.prettyUp(Pricing.priceForProfit(profit, cm), s.roundTo)
                    val real = Pricing.profitAt(final, cm)
                    val marketLow = g.offers.filter { it.id != src.id && it.available && it.price != null }.minOfOrNull { it.price!! }
                    KV("Supplier: ${src.storeName}", money(src.price))
                    MoneyField(profitTxt, { profitTxt = it }, "Mera profit (har sale)")
                    KV("Delivery + packing", money(s.deliveryCost + s.packaging))
                    KV("COD fee ${s.codFeeBp / 100.0}% + return risk", money(Pricing.pct(final, s.codFeeBp) + Pricing.returnProvision(cm)))
                    HorizontalDivider(color = BrassSoft, modifier = Modifier.padding(vertical = 6.dp))
                    KV("Customer price", money(final), Gold, true)
                    KV("≈ USD", "\$" + "%.1f".format(final / 100.0 / s.usdRate.coerceAtLeast(1)), Muted)
                    KV("Mera asal profit", money(real), if (real >= s.minProfit) Green else Amber, true)
                    if (real > 0) KV("\$${s.targetUsd} ke liye", "${Goal.salesNeeded(s.targetPkrPaisa, real)} sales / mahina", Gold2)
                    if (marketLow != null) Text(if (final <= marketLow) "✓ Market (${money(marketLow)}) se sasta" else "⚠ Market ${money(marketLow)} hai — aap ${money(final - marketLow)} mehnge. Profit kam karein.",
                        color = if (final <= marketLow) Green else Amber, style = MaterialTheme.typography.labelMedium)
                    Gap(10.dp)
                    GoldButton(if (busy) "Tayyar ho raha…" else "Ye product bechna hai", Modifier.fillMaxWidth(), Icons.Outlined.AddShoppingCart, enabled = !busy) {
                        busy = true
                        scope.launch {
                            val id = app.repo.selectGroup(g, profit)
                            busy = false
                            ctx.toast("My Products mein add — ab images banayein")
                            nav.navigate(Routes.product(id))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniKv(label: String, value: String, sub: String, color: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall)
        Text(value, color = color, style = MaterialTheme.typography.titleMedium)
        Text(sub, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun PriceChart(points: List<PricePoint>) {
    Canvas(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp)).background(Card2)) {
        if (points.size < 2) return@Canvas
        val minX = points.first().at.toFloat(); val maxX = points.last().at.toFloat()
        val minY = points.minOf { it.price }.toFloat(); val maxY = points.maxOf { it.price }.toFloat()
        val rx = (maxX - minX).takeIf { it > 0 } ?: 1f; val ry = (maxY - minY).takeIf { it > 0 } ?: 1f
        val pad = 14f
        fun px(x: Long) = pad + (x - minX) / rx * (size.width - 2 * pad)
        fun py(y: Long) = size.height - pad - (y - minY) / ry * (size.height - 2 * pad)
        for (i in 0..3) { val yy = pad + (size.height - 2 * pad) * i / 3f; drawLine(Line, Offset(pad, yy), Offset(size.width - pad, yy), 1.5f) }
        val path = Path()
        points.forEachIndexed { i, p -> if (i == 0) path.moveTo(px(p.at), py(p.price)) else path.lineTo(px(p.at), py(p.price)) }
        drawPath(path, Gold, style = Stroke(5f))
        val hi = points.maxBy { it.price }; val lo = points.minBy { it.price }
        drawCircle(Red, 9f, Offset(px(hi.at), py(hi.price)))
        drawCircle(Green, 9f, Offset(px(lo.at), py(lo.price)))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun GoogleTrendsWebScreen(nav: NavHostController, q: String, geo0: String, date0: String) {
    var geo by remember { mutableStateOf(geo0) }
    var date by remember { mutableStateOf(date0.ifBlank { "today 12-m" }) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    LaunchedEffect(geo, date) { web?.loadUrl(TrendLibrary.googleTrendsUrl(q, geo, date)) }
    Page("Google Trends: $q", REGIONS.firstOrNull { it.first == geo }?.second, onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChipRow(REGIONS, geo) { geo = it }
                ChipRow(RANGES, date) { date = it }
            }
            if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth(), color = Gold, trackColor = Card2)
            AndroidView(factory = { c ->
                WebView(c).apply {
                    settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                    settings.loadWithOverviewMode = true; settings.useWideViewPort = true
                    webChromeClient = object : WebChromeClient() { override fun onProgressChanged(v: WebView?, p: Int) { progress = p } }
                    webViewClient = WebViewClient()
                    loadUrl(TrendLibrary.googleTrendsUrl(q, geo, date))
                    web = this
                }
            }, modifier = Modifier.fillMaxSize())
        }
    }
}
