package com.tayyab.marketplace.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.ItemRow
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.engine.CopyWriter
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.engine.Readiness
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The 4 steps of the whole business. */
data class StepInfo(val n: Int, val title: String, val short: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

val STEPS = listOf(
    StepInfo(1, "Product Hunt", "Hunt", Icons.Outlined.TravelExplore),
    StepInfo(2, "Details & Price", "Details", Icons.Outlined.EditNote),
    StepInfo(3, "Images & Video", "Images", Icons.Outlined.PhotoCamera),
    StepInfo(4, "Ready for Market", "Market", Icons.Outlined.Storefront)
)

/** 1 — 2 — 3 — 4 progress bar shown on top of every product. */
@Composable
fun Stepper(current: Int, reached: Int, onStep: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        STEPS.forEachIndexed { i, st ->
            val done = st.n < current || st.n <= reached && st.n != current
            val active = st.n == current
            Column(Modifier.weight(1f).clickable(enabled = st.n <= maxOf(reached, current)) { onStep(st.n) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(2.dp).background(if (i == 0) Color.Transparent else if (st.n <= maxOf(current, reached)) Gold else Line))
                    Box(
                        Modifier.size(34.dp).clip(CircleShape)
                            .background(if (active) GoldBrush else if (done) androidx.compose.ui.graphics.Brush.linearGradient(listOf(Green, Green)) else androidx.compose.ui.graphics.Brush.linearGradient(listOf(Card2, Card2)))
                            .border(1.dp, if (active) Gold2 else Line, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (done && !active) Icon(Icons.Outlined.Check, null, tint = Navy, modifier = Modifier.size(18.dp))
                        else Text("${st.n}", color = if (active) Color(0xFF1A1200) else Muted, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.weight(1f).height(2.dp).background(if (i == STEPS.lastIndex) Color.Transparent else if (st.n < maxOf(current, reached)) Gold else Line))
                }
                Gap(4.dp)
                Text(st.short, color = if (active) Gold2 else Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// =====================================================================
// ONE PRODUCT — guided through steps 1→4
// =====================================================================

@Composable
fun JourneyScreen(nav: NavHostController, id: Long, startStep: Int) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val l0 by remember { app.repo.listing(id) }.collectAsState(initial = null)
    var step by remember { mutableIntStateOf(startStep) }
    LaunchedEffect(l0?.id) { val l = l0; if (l != null && step == 0) step = l.stage; app.repo.refreshListingMarket(id) }
    val l = l0
    val scroll = rememberScrollState()
    LaunchedEffect(step) { scroll.scrollTo(0) }
    Page(l?.title ?: "Product", l?.let { "${it.code} • Step ${step.coerceAtLeast(1)} / 4" }, onBack = { nav.popBackStack() }) { pad ->
        if (l == null || step == 0) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center), color = Gold) }; return@Page }
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { Stepper(step, l.stage) { step = it } }
            Column(Modifier.weight(1f).verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                StepTitle(STEPS[step - 1])
                when (step) {
                    1 -> HuntSummary(l, nav)
                    2 -> DetailsStep(l)
                    3 -> { PhotoManager(l); StudioContent(l) }
                    else -> SellContent(l, nav)
                }
                Gap(20.dp)
            }
            // ---- bottom bar: back / next ----
            Row(Modifier.fillMaxWidth().background(Navy2).navigationBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (step > 1) GhostButton("← ${STEPS[step - 2].short}", Modifier.weight(1f)) { step-- }
                if (step < 4) GoldButton("Agla: ${STEPS[step].title} →", Modifier.weight(2f)) {
                    val next = step + 1
                    scope.launch { if (l.stage < next) app.repo.setStage(l.id, next) }
                    step = next
                } else GoldButton("Store dekho", Modifier.weight(2f), Icons.Outlined.Storefront) { nav.tab(Routes.STORE) }
            }
        }
    }
}

@Composable
private fun StepTitle(st: StepInfo) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Gold.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) { Icon(st.icon, null, tint = Gold) }
        WGap(10.dp)
        Column {
            Text("STEP ${st.n}", color = Gold2, style = MaterialTheme.typography.labelSmall)
            Text(st.title, color = Ink, style = MaterialTheme.typography.titleLarge)
        }
    }
}

// ---------------- step 1: what we found ----------------

@Composable
private fun HuntSummary(l: Listing, nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var market by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    LaunchedEffect(l.id) { market = app.repo.marketFor(l) }
    Glass {
        Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)) {
            if (l.mainImage != null) AsyncImage(l.mainImage, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(10.dp))
        }
        Gap(10.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(l.title, color = Ink, style = MaterialTheme.typography.titleMedium)
                if (l.supplierName.isNotBlank()) Text("Supplier: ${l.supplierName} • cost ${money(l.cost)}", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            if (l.oppScore > 0) ScoreRing(l.oppScore, 58.dp, "score")
        }
        if (l.demandScore > 0) { Gap(6.dp); Tag("Demand ${l.demandScore}/100", if (l.demandScore >= 60) Green else Gold) }
    }
    if (market.isNotEmpty()) {
        Section("Market mein ye product")
        MarketList(market, l.price)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GhostButton("Supplier page", Modifier.weight(1f), Icons.Outlined.OpenInNew, enabled = l.supplierUrl.isNotBlank()) { ctx.openUrl(l.supplierUrl) }
        GhostButton("Product badlo", Modifier.weight(1f), Icons.Outlined.SwapHoriz) { scope.launch { app.repo.deleteListing(l); nav.popBackStack() } }
    }
}

@Composable
private fun MarketList(rows: List<ItemRow>, myPrice: Long?) {
    Glass(padding = 10.dp) {
        val low = rows.firstOrNull { it.available }?.id
        rows.take(8).forEach { r ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (r.id == low) Green.copy(alpha = 0.1f) else Color.Transparent).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(r.storeName, color = Ink, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f), maxLines = 1)
                if (!r.available) { Tag("out", Red); WGap(6.dp) }
                Text(money(r.price), color = if (r.id == low) Green else Ink, fontWeight = FontWeight.Bold)
            }
        }
        if (myPrice != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Gold.copy(alpha = 0.12f)).padding(8.dp)) {
            Text("Meri price", color = Gold2, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text(money(myPrice), color = Gold2, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------- step 2: details & pricing ----------------

@Composable
private fun DetailsStep(l: Listing) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var title by remember(l.id) { mutableStateOf(l.title) }
    var features by remember(l.id) { mutableStateOf(l.features) }
    var desc by remember(l.id) { mutableStateOf(l.description) }
    var costTxt by remember(l.id) { mutableStateOf(Money.toEditText(l.cost)) }
    var priceTxt by remember(l.id) { mutableStateOf(Money.toEditText(l.price)) }
    var oldTxt by remember(l.id) { mutableStateOf(Money.toEditText(l.oldPrice)) }
    var market by remember { mutableStateOf<List<ItemRow>>(emptyList()) }
    LaunchedEffect(l.id) { market = app.repo.marketFor(l) }
    val cost = parseMoney(costTxt)
    val price = parseMoney(priceTxt)
    val competitorLow = market.filter { it.available && it.id != l.supplierItemId }.mapNotNull { it.price }.minOrNull() ?: l.marketLow
    val plan = remember(cost, competitorLow, s) { cost?.let { Pricing.plan(it, s, competitorLow) } }

    fun current() = l.copy(title = title.trim(), features = features.trim(), description = desc.trim(), cost = cost, price = price, oldPrice = parseMoney(oldTxt))
    // auto-save when leaving the step
    DisposableEffect(l.id) { onDispose { val c = current(); app.scope.launch { app.repo.saveDetails(c) } } }

    // ---- A. pricing ----
    Section("A. Price — comparison + profit")
    if (market.isNotEmpty()) MarketList(market, price)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MoneyField(costTxt, { costTxt = it }, "Meri cost (supplier)", Modifier.weight(1f))
        MoneyField(priceTxt, { priceTxt = it }, "Bechne ki price", Modifier.weight(1f))
    }
    plan?.let { p ->
        Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            p.options.forEach { o ->
                val sel = o.price == price
                Column(Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(if (sel) Gold.copy(alpha = 0.18f) else Card)
                    .border(1.dp, if (sel) Gold else Line, RoundedCornerShape(16.dp)).clickable { priceTxt = Money.toEditText(o.price) }.padding(10.dp)) {
                    Text(o.label, color = if (sel) Gold2 else Muted, style = MaterialTheme.typography.labelSmall)
                    Text(money(o.price), color = Ink, style = MaterialTheme.typography.titleMedium)
                    Text("profit ${money(o.profit)}", color = if (o.profit >= 0) Green else Red, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        Text(p.note, color = Muted, style = MaterialTheme.typography.labelSmall)
    }
    if (cost != null && price != null) {
        val cm = CostModel.of(cost, s)
        val profit = Pricing.profitAt(price, cm)
        Glass(highlight = profit >= s.minProfit) {
            KV("Cost", money(cost)); KV("Delivery + packing", money(s.deliveryCost + s.packaging))
            KV("COD fee + return risk", money(Pricing.pct(price, s.codFeeBp) + Pricing.returnProvision(cm)))
            HorizontalDivider(color = Line, modifier = Modifier.padding(vertical = 6.dp))
            KV("Mera profit / sale", money(profit), if (profit >= s.minProfit) Green else if (profit > 0) Amber else Red, true)
            if (profit > 0) {
                val need = Goal.salesNeeded(s.targetPkrPaisa, profit)
                KV("\$${s.targetUsd} / mahina ke liye", "$need sales (${"%.1f".format(Goal.perDay(need, s.workDays))} / din)", Gold2)
            }
            if (competitorLow != null && price > competitorLow) Text("⚠ Competitor ${money(competitorLow)} par hai — aap mehnge hain.", color = Amber, style = MaterialTheme.typography.labelSmall)
        }
    }
    MoneyField(oldTxt, { oldTxt = it }, "Market price (kati hui dikhegi, optional)")

    // ---- B. text ----
    Section("B. Title & description")
    Field(title, { title = it }, "Title (${title.length}/80)")
    Field(features, { features = it }, "Features (har line ek)", singleLine = false, minLines = 3)
    GhostButton("✨ Description khud likho", Modifier.fillMaxWidth(), Icons.Outlined.AutoAwesome) {
        val c = current()
        title = CopyWriter.title(c.title, c.brand)
        desc = CopyWriter.description(c.copy(title = title), s)
        ctx.toast("Likh diya — zarurat ho to edit karein")
    }
    Field(desc, { desc = it }, "Description", singleLine = false, minLines = 6)
    GoldButton("Save", Modifier.fillMaxWidth(), Icons.Outlined.Save) { scope.launch { app.repo.saveDetails(current()); ctx.toast("Save ✓") } }
}

// ---------------- step 3: photos ----------------

@Composable
fun PhotoManager(l: Listing) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(8)) { uris: List<Uri> ->
        scope.launch {
            val refs = withContext(Dispatchers.IO) { uris.mapNotNull { app.images.importPicked(it) } }
            if (refs.isNotEmpty()) app.repo.setImages(l.id, l.imageList + refs)
        }
    }
    Section("A. Product photos (${l.imageList.size})")
    Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        l.imageList.forEachIndexed { i, ref ->
            Box {
                Thumb(ref, 78.dp)
                if (i == 0) Box(Modifier.align(Alignment.BottomStart).padding(4.dp)) { Tag("Main", Gold) }
                Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(Red).clickable {
                    scope.launch { app.repo.setImages(l.id, l.imageList - ref) }
                }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Close, null, tint = Color.White, modifier = Modifier.size(14.dp)) }
            }
        }
        Box(Modifier.size(78.dp).clip(RoundedCornerShape(14.dp)).background(Card2).clickable {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Outlined.AddPhotoAlternate, null, tint = Gold); Text("Gallery", color = Muted, style = MaterialTheme.typography.labelSmall) }
        }
    }
    if (l.imageList.size < 3) Text("3+ photos se sale ka chance barhta hai.", color = Amber, style = MaterialTheme.typography.labelSmall)
    Section("B. Poster & video ad")
}

// =====================================================================
// STEP TABS 2 & 3 — products waiting at that step
// =====================================================================

@Composable
fun StepListScreen(nav: NavHostController, stage: Int) {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    val list = listings.filter { it.stage == stage }
    val st = STEPS[stage - 1]
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().background(Navy).statusBarsPadding(),
        contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(2) }) {
            Hero {
                Text("STEP ${st.n}", color = Gold2, style = MaterialTheme.typography.labelSmall)
                Text(st.title, color = Ink, style = MaterialTheme.typography.headlineSmall)
                Gap(4.dp)
                Text(when (stage) {
                    2 -> "Har product ki price (comparison + profit) aur title / description yahan pakki karein."
                    else -> "Photos, premium poster aur video ad banayein — phir product Market mein chala jayega."
                }, color = Muted, style = MaterialTheme.typography.bodySmall)
                Gap(10.dp)
                Stepper(stage, stage) { n -> if (n == 1) nav.tab(Routes.HUNT) else if (n == 4) nav.tab(Routes.STORE) else nav.tab(if (n == 2) Routes.DETAILS else Routes.IMAGES) }
            }
        }
        if (list.isEmpty()) item(span = { GridItemSpan(2) }) {
            Empty("Is step par koi product nahi", if (stage == 2) "Step 1 (Hunt) mein product chunein — wo yahan aa jayega." else "Step 2 mukammal karein — product yahan aa jayega.", st.icon) {
                GoldButton(if (stage == 2) "Step 1: Hunt" else "Step 2: Details", icon = Icons.Outlined.ArrowForward) { nav.tab(if (stage == 2) Routes.HUNT else Routes.DETAILS) }
            }
        }
        items(list, key = { it.id }) { l -> ListingTile(l, s) { nav.navigate(Routes.journey(l.id, stage)) } }
    }
}

/** Big step cards on the home screen. */
@Composable
fun ProcessBoard(counts: List<Pair<Int, String>>, onStep: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        STEPS.forEachIndexed { i, st ->
            val (n, sub) = counts.getOrElse(i) { 0 to "" }
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).border(1.dp, Line, RoundedCornerShape(20.dp)).clickable { onStep(st.n) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(GoldBrush), contentAlignment = Alignment.Center) {
                    Text("${st.n}", color = Color(0xFF1A1200), style = MaterialTheme.typography.titleLarge)
                }
                WGap(12.dp)
                Column(Modifier.weight(1f)) {
                    Text(st.title, color = Ink, style = MaterialTheme.typography.titleMedium)
                    Text(sub, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("$n", color = Gold2, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.End)
                WGap(6.dp)
                Icon(Icons.Outlined.ChevronRight, null, tint = Muted)
            }
        }
    }
}

@Suppress("unused") private fun readiness(l: Listing, s: com.tayyab.marketplace.data.AppSettings) = Readiness.score(Readiness.check(l, s))
