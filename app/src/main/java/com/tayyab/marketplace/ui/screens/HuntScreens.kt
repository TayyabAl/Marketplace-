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

// ---------------- suppliers ----------------

@Composable
fun SuppliersList(nav: NavHostController) {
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
        if (stores.any { it.lastError.contains("Connection failed", true) || it.lastError.contains("internet", true) }) item { NetDoctor() }
        items(stores, key = { it.id }) { st -> StoreCard(st, nav) { scope.launch { busy = st.name; app.repo.sync(st) { p, n -> busy = "${st.name}: page $p • $n" }; busy = null } } }
    }
}

/** Finds out whether the phone / app has internet, and opens the right setting. */
@Composable
private fun NetDoctor() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<List<Pair<String, Boolean>>?>(null) }
    var busy by remember { mutableStateOf(false) }
    Glass(highlight = true) {
        Text("Websites se connection nahi ho raha", color = Red, style = MaterialTheme.typography.titleSmall)
        Text("Check karte hain masla phone ka hai, app ki permission ka, ya website ka.", color = Muted, style = MaterialTheme.typography.labelSmall)
        Gap(8.dp)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Card2)
        else GoldButton(if (result == null) "Internet check karo" else "Dobara check", Modifier.fillMaxWidth(), Icons.Outlined.NetworkCheck) {
            busy = true
            scope.launch {
                val app = ctx.applicationContext as com.tayyab.marketplace.MarketApp
                fun ok(r: com.tayyab.marketplace.core.net.FetchResult) = r is com.tayyab.marketplace.core.net.FetchResult.Success
                val g = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ok(com.tayyab.marketplace.core.net.HttpClient.fetchHtml("https://www.google.com/")) }
                val j = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ok(com.tayyab.marketplace.core.net.HttpClient.fetchJson("https://japanelectronics.com.pk/products.json?limit=1")) }
                val w = com.tayyab.marketplace.core.net.WebFetcher.text(app, "https://japanelectronics.com.pk/products.json?limit=1")?.trim()?.startsWith("{") == true
                result = listOf("App se Google" to g, "App se Japan Electronics" to j, "Browser engine se Japan Electronics" to w)
                busy = false
            }
        }
        result?.let { r ->
            Gap(8.dp)
            r.forEach { (k, v) -> KV(k, if (v) "✓ chal raha" else "✗ nahi", if (v) Green else Red) }
            Gap(6.dp)
            val msg = when {
                !r[0].second && !r[2].second -> "App ko internet nahi mil raha. Phone Settings → Apps → Marketplace 360 → \"Restrict data usage\" mein Wi-Fi aur Mobile data dono ON karein, Battery saver band karein, phir dobara Sync."
                r[2].second && !r[1].second -> "Normal raasta band hai lekin browser engine se data aa raha hai — app ab khud isi raaste se sync karegi. \"Sab sync\" dabayein."
                r[0].second && !r[1].second && !r[2].second -> "Internet theek hai, lekin aap ka network / ISP is website (Shopify) ko rok raha hai. Wi-Fi ki jagah mobile data (ya ulta) try karein."
                else -> "Sab theek hai — \"Sab sync\" dabayein."
            }
            Text(msg, color = Ink, style = MaterialTheme.typography.bodySmall)
            Gap(8.dp)
            GhostButton("App ki settings kholo", Modifier.fillMaxWidth(), Icons.Outlined.Settings) {
                runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        }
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
                Glass(padding = 10.dp, onClick = { nav.navigate(Routes.trendForItem(r.id)) }) {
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

