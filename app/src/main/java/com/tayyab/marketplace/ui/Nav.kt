package com.tayyab.marketplace.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tayyab.marketplace.ui.screens.*
import com.tayyab.marketplace.ui.theme.*

object Routes {
    const val HOME = "home"; const val TRENDS = "trends"; const val PRODUCTS = "products"; const val ORDERS = "orders"
    const val PROFILE = "profile"; const val WELCOME = "welcome"; const val SUPPLIERS = "suppliers"; const val ADS = "ads"
    fun trends(q: String) = "trendsq?q=${Uri.encode(q)}"
    fun trend(key: String) = "trend/${Uri.encode(key)}"
    fun trendForItem(itemId: Long) = trend("item$itemId")
    fun googleTrends(q: String, geo: String = "PK", date: String = "today 12-m") = "gtrends?q=${Uri.encode(q)}&geo=$geo&date=${Uri.encode(date)}"
    fun adSpy(q: String, country: String = "PK", storeId: Long = 0) = "adspy?q=${Uri.encode(q)}&c=$country&store=$storeId"
    fun product(id: Long) = "product/$id"
    fun listing(id: Long) = product(id)
    fun studio(id: Long) = "studio/$id"
    fun supplier(id: Long = 0) = "supplier/$id"
    fun catalog(storeId: Long, q: String = "") = "catalog/$storeId?q=${Uri.encode(q)}"
    fun order(id: Long = 0, listingId: Long = 0) = "order/$id?listing=$listingId"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.SpaceDashboard),
    Tab(Routes.TRENDS, "Trends", Icons.Outlined.TrendingUp),
    Tab(Routes.PRODUCTS, "My Products", Icons.Outlined.Inventory2),
    Tab(Routes.ORDERS, "Orders", Icons.Outlined.ReceiptLong)
)

fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true; restoreState = true
}

@Composable
fun AppRoot(deepLink: String?, consumed: () -> Unit) {
    val nav = rememberNavController()
    val app = LocalApp.current
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val start = remember { if (app.settings.current.onboarded) Routes.HOME else Routes.WELCOME }
    LaunchedEffect(deepLink) { if (deepLink != null) { nav.navigate(deepLink); consumed() } }

    Scaffold(
        containerColor = Navy,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = { if (tabs.any { it.route == current }) BottomBar(current) { nav.tab(it) } }
    ) { pad ->
        NavHost(nav, start, Modifier.fillMaxSize().padding(bottom = pad.calculateBottomPadding())) {
            composable(Routes.WELCOME) { WelcomeScreen { nav.navigate(Routes.HOME) { popUpTo(Routes.WELCOME) { inclusive = true } } } }
            composable(Routes.HOME) { HomeScreen(nav) }
            composable(Routes.TRENDS) { TrendsScreen(nav, "") }
            composable("trendsq?q={q}", listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { TrendsScreen(nav, it.arguments?.getString("q").orEmpty(), showBack = true) }
            composable(Routes.PRODUCTS) { MyProductsScreen(nav) }
            composable(Routes.ORDERS) { OrdersScreen(nav) }
            composable(Routes.PROFILE) { ProfileScreen(nav) }
            composable(Routes.SUPPLIERS) { SuppliersScreen(nav) }
            composable(Routes.ADS) { AdsScreen(nav) }
            composable("trend/{key}", listOf(navArgument("key") { type = NavType.StringType })) { TrendDetailScreen(nav, it.arguments?.getString("key").orEmpty()) }
            composable("gtrends?q={q}&geo={geo}&date={date}", listOf(
                navArgument("q") { type = NavType.StringType; defaultValue = "" }, navArgument("geo") { type = NavType.StringType; defaultValue = "PK" },
                navArgument("date") { type = NavType.StringType; defaultValue = "today 12-m" })) {
                GoogleTrendsWebScreen(nav, it.arguments?.getString("q").orEmpty(), it.arguments?.getString("geo").orEmpty(), it.arguments?.getString("date").orEmpty())
            }
            composable("adspy?q={q}&c={c}&store={store}", listOf(
                navArgument("q") { type = NavType.StringType; defaultValue = "" }, navArgument("c") { type = NavType.StringType; defaultValue = "PK" },
                navArgument("store") { type = NavType.LongType; defaultValue = 0L })) {
                AdSpyScreen(nav, it.arguments?.getString("q").orEmpty(), it.arguments?.getString("c") ?: "PK", it.arguments?.getLong("store") ?: 0)
            }
            composable("product/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ProductScreen(nav, it.arguments?.getLong("id") ?: 0) }
            composable("studio/{id}", listOf(navArgument("id") { type = NavType.LongType })) { PlatformStudioScreen(nav, it.arguments?.getLong("id") ?: 0) }
            composable("supplier/{id}", listOf(navArgument("id") { type = NavType.LongType })) { SupplierEditScreen(nav, it.arguments?.getLong("id") ?: 0) }
            composable("catalog/{id}?q={q}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("q") { type = NavType.StringType; defaultValue = "" })) {
                CatalogScreen(nav, it.arguments?.getLong("id") ?: 0, it.arguments?.getString("q").orEmpty())
            }
            composable("order/{id}?listing={listing}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("listing") { type = NavType.LongType; defaultValue = 0L })) {
                OrderEditScreen(nav, it.arguments?.getLong("id") ?: 0, it.arguments?.getLong("listing") ?: 0)
            }
        }
    }
}

@Composable
private fun BottomBar(current: String?, onTab: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Navy2)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(BrassSoft))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { t ->
                val sel = t.route == current
                Column(Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(16.dp)).clickable { onTab(t.route) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(width = 56.dp, height = 30.dp).clip(RoundedCornerShape(15.dp)).background(if (sel) Card2 else Navy2), contentAlignment = Alignment.Center) {
                        Icon(t.icon, t.label, tint = if (sel) Gold else Muted, modifier = Modifier.size(22.dp))
                    }
                    Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) Gold else Muted, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 2.dp))
                    Box(Modifier.padding(top = 2.dp).size(width = 18.dp, height = 2.dp).clip(RoundedCornerShape(1.dp)).background(if (sel) Brass else Navy2))
                }
            }
        }
    }
}
