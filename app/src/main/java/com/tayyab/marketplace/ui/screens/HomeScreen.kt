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
    LaunchedEffect(itemCount) { top = app.repo.opportunities(limit = 60) }
    val openOrders = orders.count { it.status in com.tayyab.marketplace.data.OrderStatus.open }
    val resume = listings.filter { it.stage < 4 }.maxByOrNull { it.updatedAt }

    fun scan() {
        if (busy != null) return
        scope.launch {
            busy = "Suppliers sync…"
            runCatching { app.repo.syncAll { busy = it } }
            busy = "Google Trends + search…"
            runCatching { app.repo.refreshTrends() }
            busy = "Products rank ho rahe hain…"
            top = app.repo.opportunities(limit = 60)
            busy = null
        }
    }

    LazyColumn(Modifier.fillMaxSize().background(Navy).statusBarsPadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(GoldBrush), contentAlignment = Alignment.Center) {
                    Text(s.businessName.take(1).uppercase(), color = Color(0xFF1A1200), fontWeight = FontWeight.Bold)
                }
                WGap(10.dp)
                Column(Modifier.weight(1f)) {
                    Text("Assalam o Alaikum 👋", color = Muted, style = MaterialTheme.typography.labelMedium)
                    Text(s.businessName, color = Ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                BadgedBox(badge = { if (openOrders > 0) Badge(containerColor = Gold, contentColor = Navy) { Text("$openOrders") } }) {
                    IconButton(onClick = { nav.navigate(Routes.ORDERS) }) { Icon(Icons.Outlined.ReceiptLong, "Orders", tint = Ink) }
                }
                IconButton(onClick = { nav.navigate(Routes.PROFILE) }) { Icon(Icons.Outlined.Settings, "Settings", tint = Ink) }
            }
        }
        // ---- goal ----
        item {
            Hero {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("MAHANA TARGET", color = Gold2, style = MaterialTheme.typography.labelSmall)
                        Text("\$${s.targetUsd}  •  ${money(goal.target)}", color = Ink, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    }
                    ScoreRing((goal.progress * 100).toInt(), 56.dp, "%")
                }
                Gap(8.dp); Bar(goal.progress); Gap(8.dp)
                Row {
                    Stat(money(goal.earned), "kamaya", Modifier.weight(1.2f), Green)
                    Stat(if (goal.salesNeeded >= 9999) "—" else "${goal.salesNeeded}", "sales baqi", Modifier.weight(1f), Gold2)
                    Stat("%.1f".format(goal.perDay), "sales / din", Modifier.weight(1f))
                }
            }
        }
        // ---- the process ----
        item { Section("Mera process") }
        item {
            val st = listings.groupBy { it.stage }
            val market = st[4].orEmpty()
            ProcessBoard(listOf(
                (top?.size ?: 0) to (if (top.isNullOrEmpty()) "Market scan karein — products aa jayenge" else "products chunne ke liye tayyar"),
                (st[2]?.size ?: 0) to "price + description pakki karni hai",
                (st[3]?.size ?: 0) to "poster / video banana hai",
                market.size to "${market.count { it.status == com.tayyab.marketplace.data.ListingStatus.LIVE }} live • post karne ke liye ready"
            )) { n -> nav.tab(when (n) { 1 -> Routes.HUNT; 2 -> Routes.DETAILS; 3 -> Routes.IMAGES; else -> Routes.STORE }) }
        }
        resume?.let { r ->
            item {
                Glass(highlight = true, onClick = { nav.navigate(Routes.journey(r.id, r.stage)) }) {
                    Text("JAHAN CHHORA THA", color = Gold2, style = MaterialTheme.typography.labelSmall)
                    Gap(6.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Thumb(r.mainImage, 54.dp); WGap(10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(r.title, color = Ink, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Step ${r.stage}: ${STEPS[r.stage - 1].title}", color = Gold, style = MaterialTheme.typography.labelMedium)
                        }
                        Icon(Icons.Outlined.PlayCircle, null, tint = Gold, modifier = Modifier.size(34.dp))
                    }
                }
            }
        }
        item {
            if (busy != null) Glass { Text(busy.orEmpty(), color = Gold2, style = MaterialTheme.typography.labelMedium); Gap(6.dp); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }
            else GoldButton("Market scan karo (suppliers + trends)", Modifier.fillMaxWidth(), Icons.Outlined.Radar) { scan() }
        }
        // ---- best picks ----
        item { Section("Aaj ke best products", "Step 1 →") { nav.tab(Routes.HUNT) } }
        item {
            val list = top
            when {
                list == null -> LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line)
                list.isEmpty() -> Text("Abhi data nahi — upar \"Market scan karo\" dabayein.", color = Muted, style = MaterialTheme.typography.bodySmall)
                else -> LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list.take(8), key = { it.item.id }) { o -> OppMiniCard(o) { nav.navigate(Routes.opportunity(o.item.id)) } }
                }
            }
        }
        // ---- alerts ----
        if (events.isNotEmpty()) {
            item { Section("Alerts") }
            items(events.take(4), key = { it.id }) { e ->
                Glass(padding = 12.dp, onClick = { e.listingId?.let { nav.navigate(Routes.listing(it)) } ?: e.itemId?.let { nav.navigate(Routes.opportunity(it)) } }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Tag(EventKind.label(e.kind), when (e.kind) { EventKind.PRICE_DROP, EventKind.HOT -> Green; EventKind.UNDERCUT, EventKind.MARGIN_RISK, EventKind.OUT -> Red; else -> Gold })
                        WGap(8.dp)
                        Text(e.title, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { Text("Marketplace 360 • Prepared by Tayyab Shoukat", color = Muted.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall) }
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
