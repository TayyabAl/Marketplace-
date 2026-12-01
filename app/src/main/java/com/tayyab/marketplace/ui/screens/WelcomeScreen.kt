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
                Text("M", color = Color.White, style = MaterialTheme.typography.headlineMedium)
            }
            Gap(12.dp)
            Text("Marketplace 360", color = Ink, style = MaterialTheme.typography.headlineMedium)
            Text("Trend → Price → Design → Live", color = Brass, style = MaterialTheme.typography.titleSmall)
            Gap(8.dp)
            Text("Trending products dhoondo, bina stock khareede apne Mini Store mein lagao, aur WhatsApp + Marketplace par premium posters aur video ke sath becho.",
                color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        listOf(
            Icons.Outlined.TrendingUp to "Trends — Google Trends, Meta Ad Library aur supplier database, sab app ke andar",
            Icons.Outlined.Calculate to "Price — cost + mera profit + COD, har competitor se comparison",
            Icons.Outlined.Palette to "Design — WhatsApp, Marketplace, Instagram, FB ad, Shopify, Etsy ki images + video",
            Icons.Outlined.RocketLaunch to "Live — kis platform par live hai, aur price badalne par alert"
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
