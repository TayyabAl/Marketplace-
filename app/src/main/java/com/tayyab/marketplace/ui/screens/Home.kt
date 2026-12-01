package com.tayyab.marketplace.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.tayyab.marketplace.media.PosterFormat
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

    LaunchedEffect(Unit) { if (app.debugAutoScan) { app.debugAutoScan = false; scan() } }

    // ---- the 6-step road to $700 ----
    val alerts = events.count { !it.read && (it.kind == EventKind.UNDERCUT || it.kind == EventKind.MARGIN_RISK || it.kind == EventKind.OUT || it.kind == EventKind.PRICE_DROP) }
    val priced = listings.count { it.price != null && it.cost != null }
    val designed = listings.count { l -> PosterFormat.all.any { designFile(app, l, it).exists() } || l.videoFile.isNotBlank() }
    val live = listings.count { Platforms.parse(it.platforms).isNotEmpty() }
    val steps = listOf(
        RoadStep(Icons.Outlined.TravelExplore, "Product hunt", if (itemCount == 0) "Market scan karein — products aayenge" else "$itemCount products library mein • trends dekhein", itemCount > 0 && listings.isNotEmpty()) { if (itemCount == 0) scan() else nav.tab(Routes.TRENDS) },
        RoadStep(Icons.Outlined.Calculate, "Price suggest", if (listings.isEmpty()) "Pehle product chunein" else "$priced / ${listings.size} products ki price set", listings.isNotEmpty() && priced == listings.size) { nav.tab(if (listings.isEmpty()) Routes.TRENDS else Routes.PRODUCTS) },
        RoadStep(Icons.Outlined.Palette, "Image design", if (listings.isEmpty()) "Product chunne ke baad" else "$designed / ${listings.size} ki images tayyar", listings.isNotEmpty() && designed == listings.size) { nav.tab(Routes.PRODUCTS) },
        RoadStep(Icons.Outlined.RocketLaunch, "Product live", if (listings.isEmpty()) "Images ke baad" else "$live / ${listings.size} live (WhatsApp, Marketplace…)", listings.isNotEmpty() && live == listings.size) { nav.tab(Routes.PRODUCTS) },
        RoadStep(Icons.Outlined.NotificationsActive, "Price notification", if (alerts > 0) "$alerts naye alerts — dekhein" else "Price badle gi to yahan aur notification", alerts == 0 && live > 0) { nav.tab(Routes.PRODUCTS) },
        RoadStep(Icons.Outlined.Payments, "Earn \$${s.targetUsd}", "\$${goal.earned / 100 / s.usdRate.coerceAtLeast(1)} kamaye • ${if (goal.salesNeeded >= 9999) "—" else goal.salesNeeded.toString()} sales baqi", goal.progress >= 1f) { nav.tab(Routes.ORDERS) }
    )
    val nextIdx = steps.indexOfFirst { !it.done }.let { if (it < 0) steps.lastIndex else it }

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
        // ---- the road ----
        item { RoadStrip(steps, nextIdx) }
        item { NextCard(nextIdx + 1, steps[nextIdx]) }
        item {
            if (busy != null) Glass { Text(busy.orEmpty(), color = Gold, style = MaterialTheme.typography.labelMedium); Gap(6.dp); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Card2) }
            else GoldButton("Market scan karo", Modifier.fillMaxWidth(), Icons.Outlined.Radar) { scan() }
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

private class RoadStep(val icon: ImageVector, val title: String, val status: String, val done: Boolean, val go: () -> Unit)

private val SHORT = listOf("Hunt", "Price", "Design", "Live", "Alerts", "Earn")

/** The 6 steps as one compact line: ✓ done, ● now, ○ later. */
@Composable
private fun RoadStrip(steps: List<RoadStep>, next: Int) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(20.dp)).padding(horizontal = 8.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            steps.forEachIndexed { i, st ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(2.dp).background(if (i == 0) Color.Transparent else if (i <= next) Brass else Line))
                        Box(Modifier.weight(1f).height(2.dp).background(if (i == steps.lastIndex) Color.Transparent else if (i < next) Brass else Line))
                    }
                    Box(Modifier.size(if (i == next) 38.dp else 30.dp).clip(CircleShape)
                        .background(if (st.done) Green else if (i == next) Gold else Card2)
                        .border(if (i == next) 2.dp else 1.dp, if (i == next) Brass else Line, CircleShape)
                        .clickable(onClick = st.go), contentAlignment = Alignment.Center) {
                        Icon(if (st.done) Icons.Outlined.Check else st.icon, null, tint = if (st.done || i == next) Color.White else Muted, modifier = Modifier.size(if (i == next) 20.dp else 16.dp))
                    }
                }
            }
        }
        Gap(6.dp)
        Row(Modifier.fillMaxWidth()) {
            SHORT.forEachIndexed { i, l ->
                Text(l, color = if (i == next) Gold else Muted, style = MaterialTheme.typography.labelSmall, fontWeight = if (i == next) FontWeight.Bold else FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** One big card: what to do now. */
@Composable
private fun NextCard(n: Int, st: RoadStep) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Card).border(1.5.dp, Brass, RoundedCornerShape(22.dp)).padding(16.dp)) {
        Text("AGLA KAAM • QADAM $n / 6", color = Brass, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Gap(6.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(Card2), contentAlignment = Alignment.Center) { Icon(st.icon, null, tint = Gold, modifier = Modifier.size(26.dp)) }
            WGap(12.dp)
            Column(Modifier.weight(1f)) {
                Text(st.title, color = Ink, style = MaterialTheme.typography.titleLarge)
                Text(st.status, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Gap(12.dp)
        GoldButton("Shuru karo", Modifier.fillMaxWidth(), Icons.Outlined.ArrowForward, onClick = st.go)
    }
}

@Composable
private fun RoadRow(n: Int, st: RoadStep, next: Boolean, last: Boolean) {
    Row(Modifier.fillMaxWidth().clickable(onClick = st.go).background(if (next) Card2 else Card).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        // timeline column
        Column(Modifier.width(38.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.width(2.dp).height(10.dp).background(if (n == 1) Color.Transparent else BrassSoft))
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(11.dp)).background(if (st.done) Green else if (next) Gold else Card2)
                .border(1.dp, if (next) Brass else Line, RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                if (st.done) Icon(Icons.Outlined.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                else Icon(st.icon, null, tint = if (next) Color.White else Gold, modifier = Modifier.size(18.dp))
            }
            Box(Modifier.width(2.dp).height(10.dp).background(if (last) Color.Transparent else BrassSoft))
        }
        WGap(12.dp)
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(st.title, color = Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(st.status, color = if (next) Gold2 else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (next) Box(Modifier.clip(RoundedCornerShape(10.dp)).background(Gold).padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text("Abhi", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        } else Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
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
