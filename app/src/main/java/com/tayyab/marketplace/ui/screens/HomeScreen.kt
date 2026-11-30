package com.tayyab.marketplace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tayyab.marketplace.data.EventKind
import com.tayyab.marketplace.engine.Opportunity
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(nav: NavHostController) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val orders by app.repo.orders().collectAsState(initial = emptyList())
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    val events by remember { app.repo.events(20) }.collectAsState(initial = emptyList())
    val itemCount by app.repo.itemCount().collectAsState(initial = 0)
    var top by remember { mutableStateOf<List<Opportunity>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val goal = remember(orders, listings, s) { app.repo.goal(orders, listings, s) }
    LaunchedEffect(itemCount) { top = app.repo.opportunities(limit = 8) }

    fun refreshAll() {
        if (busy != null) return
        scope.launch {
            busy = "Suppliers sync…"
            runCatching { app.repo.syncAll { busy = it } }
            busy = "Google Trends + search…"
            runCatching { app.repo.refreshTrends() }
            busy = "Products rank ho rahe hain…"
            top = app.repo.opportunities(limit = 8)
            busy = null
        }
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Navy).statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Assalam o Alaikum 👋", color = Muted, style = MaterialTheme.typography.labelMedium)
                    Text(s.businessName, color = Ink, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(GoldBrush), contentAlignment = Alignment.Center) {
                    Text(s.businessName.take(1).uppercase(), color = Color(0xFF1A1200), fontWeight = FontWeight.Bold)
                }
            }
        }
        // ---- goal ----
        item {
            Hero {
                Text("MAHANA TARGET", color = Gold2, style = MaterialTheme.typography.labelSmall)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("\$${s.targetUsd}", color = Ink, style = MaterialTheme.typography.displaySmall)
                    WGap(8.dp)
                    Text("= ${money(goal.target)} profit", color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
                }
                Gap(8.dp)
                Bar(goal.progress)
                Gap(6.dp)
                Row {
                    Text("Kamaya: ${money(goal.earned)}", color = Green, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    Text("${(goal.progress * 100).toInt()}%", color = Gold2, style = MaterialTheme.typography.labelMedium)
                }
                Gap(12.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Stat(if (goal.salesNeeded >= 9999) "—" else "${goal.salesNeeded}", "sales baqi", Modifier.weight(1f), Gold2)
                    Stat("%.1f".format(goal.perDay), "sales / din", Modifier.weight(1f))
                    Stat(money(goal.avgProfit), "profit / sale", Modifier.weight(1.3f))
                }
                Gap(6.dp)
                Text("${goal.daysLeft} din baqi • pipeline mein ${money(goal.pipeline)} profit • zero investment: pehle order, phir supplier se khareed",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        // ---- quick actions ----
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile(Icons.Outlined.TravelExplore, "Hunt", Modifier.weight(1f)) { nav.tab(Routes.HUNT) }
                QuickTile(Icons.Outlined.Campaign, "FB Ads", Modifier.weight(1f)) { nav.navigate(Routes.ADS) }
                QuickTile(Icons.Outlined.Storefront, "Store", Modifier.weight(1f)) { nav.tab(Routes.STORE) }
                QuickTile(Icons.Outlined.Warehouse, "Suppliers", Modifier.weight(1f)) { nav.navigate(Routes.SUPPLIERS) }
            }
        }
        item {
            if (busy != null) {
                Glass { Text(busy.orEmpty(), color = Gold2, style = MaterialTheme.typography.labelMedium); Gap(6.dp); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }
            } else GoldButton("Market scan karo (suppliers + trends)", Modifier.fillMaxWidth(), Icons.Outlined.Radar) { refreshAll() }
        }
        // ---- today's best ----
        item { Section("Aaj ke best products", "Sab dekho") { nav.tab(Routes.HUNT) } }
        item {
            val list = top
            when {
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line)
                list.isEmpty() -> Glass { Empty("Abhi data nahi", "\"Market scan karo\" dabayein — suppliers ka catalogue aur Google trends aa jayenge, phir app zero-investment products rank karega.", Icons.Outlined.Radar) }
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.item.id }) { o -> OppMiniCard(o) { nav.navigate(Routes.opportunity(o.item.id)) } }
                }
            }
        }
        // ---- store snapshot ----
        item {
            val live = listings.count { it.status == "LIVE" }
            Glass(onClick = { nav.tab(Routes.STORE) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Storefront, null, tint = Gold); WGap(8.dp)
                    Text("Mera Mini Store", color = Ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
                Gap(8.dp)
                Row {
                    Stat("${listings.size}", "products", Modifier.weight(1f))
                    Stat("$live", "live", Modifier.weight(1f), Green)
                    Stat("${orders.count { it.status in com.tayyab.marketplace.data.OrderStatus.open }}", "open orders", Modifier.weight(1f), Gold2)
                }
            }
        }
        // ---- alerts ----
        if (events.isNotEmpty()) {
            item { Section("Alerts") }
            items(events.take(8), key = { it.id }) { e ->
                Glass(padding = 12.dp, onClick = { e.listingId?.let { nav.navigate(Routes.listing(it)) } ?: e.itemId?.let { nav.navigate(Routes.opportunity(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(EventKind.label(e.kind), when (e.kind) { EventKind.PRICE_DROP, EventKind.HOT -> Green; EventKind.UNDERCUT, EventKind.MARGIN_RISK, EventKind.OUT -> Red; else -> Gold })
                        WGap(8.dp)
                        Text(e.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.detail.isNotBlank()) Text(e.detail, color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item { Text("Marketplace 360 • Prepared by Tayyab Shoukat", color = Muted.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
    }
}

@Composable
private fun QuickTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Card).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Gold.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Gold) }
        Gap(6.dp)
        Text(label, color = Ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
fun OppMiniCard(o: Opportunity, onClick: () -> Unit) {
    Column(Modifier.width(210.dp).clip(RoundedCornerShape(22.dp)).background(Card).clickable(onClick = onClick).padding(12.dp)) {
        Box {
            Thumb(o.item.imageUrl, 186.dp)
            Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(RoundedCornerShape(10.dp)).background(Navy.copy(alpha = 0.85f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Text("${o.grade} • ${o.score}", color = scoreColor(o.score), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
        }
        Gap(8.dp)
        Text(o.item.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(36.dp))
        Text("Bechein: ${money(o.price)}", color = Gold2, style = MaterialTheme.typography.titleSmall)
        Text("Profit ${money(o.profit)} • ${o.item.storeName}", color = if (o.profit > 0) Green else Red, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** First run: business name, WhatsApp number, target. */
@Composable
fun WelcomeScreen(done: () -> Unit) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val s = app.settings.current
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(s.city) }
    var usd by remember { mutableStateOf(s.targetUsd.toString()) }
    Column(Modifier.fillMaxSize().background(Navy).statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Hero {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(GoldBrush), contentAlignment = Alignment.Center) {
                Text("M", color = Color(0xFF1A1200), style = MaterialTheme.typography.headlineMedium)
            }
            Gap(12.dp)
            Text("Marketplace 360", color = Ink, style = MaterialTheme.typography.headlineMedium)
            Text("Hunt → Price → Create → Sell", color = Gold2, style = MaterialTheme.typography.titleSmall)
            Gap(8.dp)
            Text("Trending products dhoondo, bina stock khareede apne Mini Store mein lagao, aur WhatsApp + Marketplace par premium posters aur video ke sath becho.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        listOf(
            Icons.Outlined.TravelExplore to "Hunt — Google Trends, Google search, FB Ads aur supplier database se products",
            Icons.Outlined.Calculate to "Price Lab — har store se comparison, asal profit, \$ target ka hisab",
            Icons.Outlined.Movie to "Studio — WhatsApp Status poster aur video ad, ek tap",
            Icons.Outlined.Storefront to "Mini Store — yahin se WhatsApp aur FB Marketplace par post"
        ).forEach { (ic, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(ic, null, tint = Gold); WGap(10.dp); Text(t, color = Ink, style = MaterialTheme.typography.bodySmall) }
        }
        Field(name, { name = it }, "Business / store ka naam", hint = "Posters aur store par yehi naam aayega")
        Field(phone, { phone = it }, "WhatsApp number", keyboard = androidx.compose.ui.text.input.KeyboardType.Phone)
        Field(city, { city = it }, "Sheher")
        Field(usd, { usd = it.filter { c -> c.isDigit() } }, "Mahana profit target (USD)", keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
        GoldButton("Shuru karein", Modifier.fillMaxWidth(), Icons.Outlined.RocketLaunch) {
            if (name.isBlank()) { ctx.toast("Business ka naam likhein"); return@GoldButton }
            app.settings.update { it.copy(onboarded = true, businessName = name.trim(), phone = phone.trim(), city = city.trim(), targetUsd = usd.toIntOrNull() ?: 700) }
            done()
        }
        Text("Prepared by Tayyab Shoukat", color = Muted, style = MaterialTheme.typography.labelSmall)
    }
}
