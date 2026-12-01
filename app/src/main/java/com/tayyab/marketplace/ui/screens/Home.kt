package com.tayyab.marketplace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tayyab.marketplace.data.EventKind
import com.tayyab.marketplace.data.OrderStatus
import com.tayyab.marketplace.data.Platforms
import com.tayyab.marketplace.engine.TrendGroup
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.launch

private data class Task(val icon: ImageVector, val text: String, val color: Color, val go: () -> Unit)

@Composable
fun HomeScreen(nav: NavHostController) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val orders by app.repo.orders().collectAsState(initial = emptyList())
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    val events by remember { app.repo.events(20) }.collectAsState(initial = emptyList())
    val itemCount by app.repo.itemCount().collectAsState(initial = 0)
    var trends by remember { mutableStateOf<List<TrendGroup>?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    val goal = remember(orders, listings, s) { app.repo.goal(orders, listings, s) }
    LaunchedEffect(itemCount) { trends = app.repo.trendLibrary().take(10) }

    fun scan() {
        if (busy != null) return
        scope.launch {
            busy = "Suppliers ka data aa raha hai…"
            runCatching { app.repo.syncAll { busy = it } }
            busy = "Google trends check…"
            runCatching { app.repo.refreshTrends() }
            trends = app.repo.trendLibrary().take(10)
            busy = null
        }
    }

    // ---- smart "today" tasks (my suggestions) ----
    val noDesign = listings.count { it.posterFile.isBlank() && it.videoFile.isBlank() }
    val notLive = listings.count { Platforms.parse(it.platforms).isEmpty() && it.waPostedAt == null && it.fbPostedAt == null }
    val risky = events.count { !it.read && (it.kind == EventKind.UNDERCUT || it.kind == EventKind.MARGIN_RISK || it.kind == EventKind.OUT) }
    val openOrders = orders.count { it.status in OrderStatus.open }
    val stale = listings.count { l -> listOfNotNull(l.waPostedAt, l.fbPostedAt).maxOrNull()?.let { System.currentTimeMillis() - it > 7L * 86_400_000 } == true }
    val tasks = buildList {
        if (itemCount == 0) add(Task(Icons.Outlined.CloudDownload, "Pehle suppliers ka data lao — neeche \"Market scan\" dabayein", Gold) { scan() })
        if (listings.isEmpty() && itemCount > 0) add(Task(Icons.Outlined.TrendingUp, "Trends se apna pehla product chunein", Gold) { nav.tab(Routes.TRENDS) })
        if (risky > 0) add(Task(Icons.Outlined.Warning, "$risky price alert — competitor sasta / supplier price barhi", Red) { nav.tab(Routes.PRODUCTS) })
        if (openOrders > 0) add(Task(Icons.Outlined.LocalShipping, "$openOrders orders par kaam baqi", Amber) { nav.tab(Routes.ORDERS) })
        if (noDesign > 0) add(Task(Icons.Outlined.Palette, "$noDesign products ki images / video baqi", Blue) { nav.tab(Routes.PRODUCTS) })
        if (notLive > 0) add(Task(Icons.Outlined.RocketLaunch, "$notLive products abhi kahin live nahi", Violet) { nav.tab(Routes.PRODUCTS) })
        if (stale > 0) add(Task(Icons.Outlined.Autorenew, "$stale listings 7 din purani — dobara post karein", Brass) { nav.tab(Routes.PRODUCTS) })
    }

    LazyColumn(Modifier.fillMaxSize().background(Navy).statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(DeepBrush).border(1.5.dp, Brass, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                    Text(s.businessName.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                }
                WGap(10.dp)
                Column(Modifier.weight(1f)) {
                    Text("Marketplace 360", color = Brass, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(s.businessName, color = Ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { nav.navigate(Routes.PROFILE) }) { Icon(Icons.Outlined.Settings, "Settings", tint = Ink) }
            }
        }
        // ---- goal ----
        item {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(DeepBrush).border(1.5.dp, Brass, RoundedCornerShape(26.dp)).padding(18.dp)) {
                Column {
                    Text("MAHANA TARGET", color = BrassSoft, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("\$${s.targetUsd}", color = Color.White, style = MaterialTheme.typography.displaySmall)
                        WGap(8.dp)
                        Text("≈ ${money(goal.target)}", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Gap(10.dp)
                    Bar(goal.progress, color = BrassSoft)
                    Gap(10.dp)
                    Row {
                        HeroStat("\$${goal.earned / 100 / s.usdRate.coerceAtLeast(1)}", "kamaye", Modifier.weight(1f))
                        HeroStat(if (goal.salesNeeded >= 9999) "—" else "${goal.salesNeeded}", "sales baqi", Modifier.weight(1f))
                        HeroStat("%.1f".format(goal.perDay), "sales / din", Modifier.weight(1f))
                    }
                }
            }
        }
        // ---- today ----
        if (tasks.isNotEmpty()) {
            item { Section("Aaj ka kaam") }
            items(tasks) { t ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(16.dp)).clickable(onClick = t.go).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(t.color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Icon(t.icon, null, tint = t.color) }
                    WGap(12.dp)
                    Text(t.text, color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
                }
            }
        }
        item {
            if (busy != null) Glass { Text(busy.orEmpty(), color = Gold, style = MaterialTheme.typography.labelMedium); Gap(6.dp); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Card2) }
            else GoldButton("Market scan (suppliers + Google trends)", Modifier.fillMaxWidth(), Icons.Outlined.Radar) { scan() }
        }
        // ---- tools ----
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tool(Icons.Outlined.QueryStats, "Google\nTrends", Modifier.weight(1f)) { nav.navigate(Routes.googleTrends(s.seedList.firstOrNull() ?: "air fryer")) }
                Tool(Icons.Outlined.Campaign, "Meta Ad\nLibrary", Modifier.weight(1f)) { nav.navigate(Routes.adSpy(s.seedList.firstOrNull() ?: "air fryer")) }
                Tool(Icons.Outlined.Warehouse, "Suppliers\ndatabase", Modifier.weight(1f)) { nav.navigate(Routes.SUPPLIERS) }
            }
        }
        // ---- top trends ----
        item { Section("Aaj ke top trends", "Sab") { nav.tab(Routes.TRENDS) } }
        item {
            val list = trends
            when {
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Card2)
                list.isEmpty() -> Text("Data nahi — \"Market scan\" dabayein.", color = Muted, style = MaterialTheme.typography.bodySmall)
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.key }) { g -> TrendMini(g) { nav.navigate(Routes.trend(g.key)) } }
                }
            }
        }
        // ---- alerts ----
        if (events.isNotEmpty()) {
            item { Section("Price alerts") }
            items(events.take(5), key = { it.id }) { e ->
                Glass(padding = 12.dp, onClick = { e.listingId?.let { nav.navigate(Routes.product(it)) } ?: e.itemId?.let { nav.navigate(Routes.trendForItem(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(EventKind.label(e.kind), when (e.kind) { EventKind.PRICE_DROP, EventKind.HOT -> Green; EventKind.UNDERCUT, EventKind.MARGIN_RISK, EventKind.OUT -> Red; else -> Gold })
                        WGap(8.dp)
                        Text(e.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (e.detail.isNotBlank()) Text(e.detail, color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        item { Text("Prepared by Tayyab Shoukat", color = Muted.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall) }
    }
}

@Composable
private fun HeroStat(v: String, l: String, modifier: Modifier) {
    Column(modifier) {
        Text(v, color = Color.White, style = MaterialTheme.typography.titleLarge, maxLines = 1)
        Text(l, color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Tool(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Card2), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Gold) }
        Gap(6.dp)
        Text(label, color = Ink, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun TrendMini(g: TrendGroup, onClick: () -> Unit) {
    Column(Modifier.width(190.dp).clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(20.dp)).clickable(onClick = onClick).padding(10.dp)) {
        Box {
            Thumb(g.image, 170.dp)
            if (g.demand > 0) Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Tag("🔥 ${g.demand}", if (g.demand >= 60) Red else Amber) }
        }
        Gap(8.dp)
        Text(g.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(34.dp))
        Text(money(g.low?.price), color = Gold, style = MaterialTheme.typography.titleSmall)
        Text("${g.stores} stores • ${g.low?.storeName.orEmpty()}", color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
