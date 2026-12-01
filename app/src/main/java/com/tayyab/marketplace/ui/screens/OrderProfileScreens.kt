package com.tayyab.marketplace.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.tayyab.marketplace.BuildConfig
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.Order
import com.tayyab.marketplace.data.OrderStatus
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import com.tayyab.marketplace.work.SyncWorker
import kotlinx.coroutines.launch

private fun statusColor(s: String) = when (s) {
    OrderStatus.DELIVERED -> Green; OrderStatus.RETURNED, OrderStatus.CANCELLED -> Red; OrderStatus.INQUIRY -> Blue; else -> Gold
}

@Composable
fun OrdersScreen(nav: NavHostController) {
    val app = LocalApp.current
    val s by app.settings.state.collectAsState()
    val orders by app.repo.orders().collectAsState(initial = emptyList())
    val listings by app.repo.listings().collectAsState(initial = emptyList())
    var filter by remember { mutableStateOf("open") }
    val goal = remember(orders, listings, s) { app.repo.goal(orders, listings, s) }
    val shown = orders.filter { when (filter) { "open" -> it.status in OrderStatus.open; "" -> true; else -> it.status == filter } }
    Page("Orders", "Inquiry → Confirm → Supplier → Courier → Delivered", onBack = { nav.popBackStack() }, fab = {
        FloatingActionButton(onClick = { nav.navigate(Routes.order()) }, containerColor = Gold, contentColor = Navy) { Icon(Icons.Outlined.Add, "New") }
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Hero {
                    Row {
                        Stat(money(goal.earned), "is mahine profit", Modifier.weight(1.2f), Green)
                        Stat(money(goal.pipeline), "pipeline", Modifier.weight(1f), Gold2)
                        Stat("${goal.deliveredThisMonth}", "delivered", Modifier.weight(0.8f))
                    }
                    Gap(8.dp); Bar(goal.progress)
                    Text("\$${s.targetUsd} target ka ${(goal.progress * 100).toInt()}%", color = Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item { ChipRow(listOf("open" to "Open", OrderStatus.INQUIRY to "Inquiry", OrderStatus.DELIVERED to "Delivered", OrderStatus.RETURNED to "Return", "" to "Sab"), filter) { filter = it } }
            if (shown.isEmpty()) item { Empty("Koi order nahi", "Customer message kare to \"+\" se inquiry likhein — follow-up aur profit app sambhalega.", Icons.Outlined.ReceiptLong) }
            items(shown, key = { it.id }) { o ->
                Glass(padding = 12.dp, onClick = { nav.navigate(Routes.order(o.id)) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${o.code} • ${o.customer.ifBlank { "Customer" }}", color = Ink, style = MaterialTheme.typography.titleSmall)
                            Text(o.title, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Tag(OrderStatus.label(o.status), statusColor(o.status))
                    }
                    Gap(4.dp)
                    Row {
                        Text(money(o.salePrice * o.qty), color = Ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text("profit ${money(o.profit)}", color = if (o.profit >= 0) Green else Red, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
            item { Gap(70.dp) }
        }
    }
}

@Composable
fun OrderEditScreen(nav: NavHostController, id: Long, listingId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = app.settings.current
    var o by remember { mutableStateOf<Order?>(null) }
    var supplierUrl by remember { mutableStateOf("") }
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var delivery by remember { mutableStateOf(Money.toEditText(s.deliveryCost + s.packaging)) }
    var advance by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("WhatsApp") }
    var status by remember { mutableStateOf(OrderStatus.INQUIRY) }
    var notes by remember { mutableStateOf("") }
    LaunchedEffect(id, listingId) {
        val existing = if (id > 0) app.db.orders().get(id) else null
        if (existing != null) {
            o = existing; customer = existing.customer; phone = existing.phone; city = existing.city; address = existing.address; title = existing.title
            price = Money.toEditText(existing.salePrice); cost = Money.toEditText(existing.cost); delivery = Money.toEditText(existing.delivery)
            advance = Money.toEditText(existing.advance.takeIf { it > 0 }); channel = existing.channel; status = existing.status; notes = existing.notes
        }
        val lid = existing?.listingId ?: listingId.takeIf { it > 0 }
        lid?.let { app.repo.getListing(it) }?.let { l ->
            supplierUrl = l.supplierUrl
            if (existing == null) { title = l.title; price = Money.toEditText(l.price); cost = Money.toEditText(l.cost) }
        }
    }
    val sale = parseMoney(price) ?: 0
    val profit = sale - (parseMoney(cost) ?: 0) - (parseMoney(delivery) ?: 0) - Pricing.pct(sale, s.codFeeBp)
    Page(o?.code ?: "Naya order", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Status", color = Muted, style = MaterialTheme.typography.labelMedium)
            ChipRow(OrderStatus.all.map { it to OrderStatus.label(it) }, status) { status = it }
            if (status == OrderStatus.CONFIRMED && supplierUrl.isNotBlank()) {
                Glass(highlight = true) {
                    Text("Zero-investment step", color = Gold2, style = MaterialTheme.typography.titleSmall)
                    Text("Customer confirm ho gaya — ab supplier se order karein aur customer ka address dein.", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Gap(6.dp)
                    GoldButton("Supplier se order karo", Modifier.fillMaxWidth(), Icons.Outlined.OpenInNew) { ctx.openUrl(supplierUrl); status = OrderStatus.SUPPLIER_ORDERED }
                }
            }
            Field(title, { title = it }, "Product")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(customer, { customer = it }, "Customer", Modifier.weight(1f))
                Field(phone, { phone = it }, "Phone", Modifier.weight(1f), keyboard = KeyboardType.Phone)
            }
            Field(city, { city = it }, "Sheher")
            Field(address, { address = it }, "Address", singleLine = false, minLines = 2)
            Text("Channel", color = Muted, style = MaterialTheme.typography.labelMedium)
            ChipRow(listOf("WhatsApp" to "WhatsApp", "Marketplace" to "Marketplace", "Call" to "Call", "Other" to "Other"), channel) { channel = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(price, { price = it }, "Sale price", Modifier.weight(1f))
                MoneyField(cost, { cost = it }, "Supplier cost", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(delivery, { delivery = it }, "Delivery + packing", Modifier.weight(1f))
                MoneyField(advance, { advance = it }, "Advance mila", Modifier.weight(1f))
            }
            Field(notes, { notes = it }, "Notes", singleLine = false, minLines = 2)
            Glass { KV("COD fee", money(Pricing.pct(sale, s.codFeeBp))); KV("Andaza profit", money(profit), if (profit >= 0) Green else Red, true) }
            if (phone.isNotBlank()) GhostButton("Customer ko WhatsApp", Modifier.fillMaxWidth(), Icons.Outlined.Chat) {
                val num = phone.filter { it.isDigit() }.let { if (it.startsWith("0")) "92" + it.drop(1) else it }
                ctx.openUrl("https://wa.me/$num?text=" + android.net.Uri.encode("Assalam o Alaikum ${customer.ifBlank { "" }}! ${s.businessName} se — aap ka order: $title (${money(sale)})."))
            }
            GoldButton("Save", Modifier.fillMaxWidth()) {
                scope.launch {
                    val base = o ?: Order(code = "", listingId = listingId.takeIf { it > 0 })
                    app.repo.saveOrder(base.copy(title = title.trim(), customer = customer.trim(), phone = phone.trim(), city = city.trim(), address = address.trim(),
                        channel = channel, salePrice = sale, cost = parseMoney(cost) ?: 0, delivery = parseMoney(delivery) ?: 0, codFee = Pricing.pct(sale, s.codFeeBp),
                        advance = parseMoney(advance) ?: 0, status = status, notes = notes.trim()))
                    nav.popBackStack()
                }
            }
            o?.let { ord -> TextButton(onClick = { scope.launch { app.repo.deleteOrder(ord); nav.popBackStack() } }) { Text("Delete", color = Red) } }
        }
    }
}

@Composable
fun ProfileScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    var name by remember { mutableStateOf(s.businessName) }
    var phone by remember { mutableStateOf(s.phone) }
    var city by remember { mutableStateOf(s.city) }
    var deliveryText by remember { mutableStateOf(s.deliveryText) }
    var usd by remember { mutableStateOf(s.targetUsd.toString()) }
    var rate by remember { mutableStateOf(s.usdRate.toString()) }
    var delivery by remember { mutableStateOf(Money.toEditText(s.deliveryCost)) }
    var packing by remember { mutableStateOf(Money.toEditText(s.packaging)) }
    var cod by remember { mutableStateOf((s.codFeeBp / 100.0).toString()) }
    var ret by remember { mutableStateOf((s.returnRiskBp / 100.0).toString()) }
    var minProfit by remember { mutableStateOf(Money.toEditText(s.minProfit)) }
    var undercut by remember { mutableStateOf(Money.toEditText(s.undercut)) }
    var maxPrice by remember { mutableStateOf(Money.toEditText(s.maxItemPrice)) }
    var seeds by remember { mutableStateOf(s.seeds) }
    Page("Profile & settings", onBack = { nav.popBackStack() }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Section("Business")
            Field(name, { name = it }, "Business naam")
            Field(phone, { phone = it }, "WhatsApp number", keyboard = KeyboardType.Phone)
            Field(city, { city = it }, "Sheher")
            Field(deliveryText, { deliveryText = it }, "Delivery line (posters / text par)")
            Section("Target")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(usd, { usd = it.filter { c -> c.isDigit() } }, "Mahana target (USD)", Modifier.weight(1f), keyboard = KeyboardType.Number)
                Field(rate, { rate = it.filter { c -> c.isDigit() } }, "1 USD = PKR", Modifier.weight(1f), keyboard = KeyboardType.Number)
            }
            Section("Har order ka kharcha")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(delivery, { delivery = it }, "Delivery", Modifier.weight(1f)); MoneyField(packing, { packing = it }, "Packing", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(cod, { cod = it }, "COD fee %", Modifier.weight(1f), keyboard = KeyboardType.Decimal); Field(ret, { ret = it }, "Return risk %", Modifier.weight(1f), keyboard = KeyboardType.Decimal)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(minProfit, { minProfit = it }, "Min profit / sale", Modifier.weight(1f)); MoneyField(undercut, { undercut = it }, "Competitor se kam", Modifier.weight(1f))
            }
            MoneyField(maxPrice, { maxPrice = it }, "Zero-risk max product price", hint = "Is se mehngi cheez par advance lena zaroori")
            Section("Hunting keywords")
            Field(seeds, { seeds = it }, "Comma se alag (Google search + FB ads ke liye)", singleLine = false, minLines = 2)
            Section("Auto scan")
            ChipRow(listOf(3, 6, 12, 24).map { it.toString() to "${it}h" }, s.syncHours.toString()) { h ->
                app.settings.update { it.copy(syncHours = h.toInt()) }; SyncWorker.schedule(ctx, h.toInt(), true)
            }
            Section("WhatsApp")
            ChipRow(listOf("biz" to "WhatsApp Business", "normal" to "Normal WhatsApp"), if (s.waBusiness) "biz" else "normal") { v -> app.settings.update { it.copy(waBusiness = v == "biz") } }
            Section("Listing zubaan")
            ChipRow(listOf("UR" to "Roman Urdu", "EN" to "English"), s.language) { v -> app.settings.update { it.copy(language = v) } }
            GoldButton("Save", Modifier.fillMaxWidth()) {
                app.settings.update {
                    it.copy(businessName = name.trim().ifBlank { it.businessName }, phone = phone.trim(), city = city.trim(), deliveryText = deliveryText.trim(),
                        targetUsd = usd.toIntOrNull() ?: it.targetUsd, usdRate = rate.toLongOrNull() ?: it.usdRate,
                        deliveryCost = parseMoney(delivery) ?: it.deliveryCost, packaging = parseMoney(packing) ?: it.packaging,
                        codFeeBp = cod.toDoubleOrNull()?.let { v -> (v * 100).toLong() } ?: it.codFeeBp,
                        returnRiskBp = ret.toDoubleOrNull()?.let { v -> (v * 100).toLong() } ?: it.returnRiskBp,
                        minProfit = parseMoney(minProfit) ?: it.minProfit, undercut = parseMoney(undercut) ?: it.undercut,
                        maxItemPrice = parseMoney(maxPrice) ?: it.maxItemPrice, seeds = seeds)
                }
                ctx.toast("Save ho gaya")
            }
            GhostButton("Supplier database", Modifier.fillMaxWidth(), Icons.Outlined.Warehouse) { nav.navigate(Routes.SUPPLIERS) }
            Glass {
                Text("MIUI / Redmi par alerts ke liye", color = Ink, style = MaterialTheme.typography.titleSmall)
                Text("Settings → Apps → Marketplace 360 → Battery saver: No restrictions, aur Autostart ON.", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text("Marketplace 360 v${BuildConfig.VERSION_NAME} • Prepared by Tayyab Shoukat", color = Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}
