package com.tayyab.marketplace.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Storefront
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
    const val HOME = "home"; const val HUNT = "hunt"; const val STORE = "store"; const val ORDERS = "orders"; const val PROFILE = "profile"
    const val DETAILS = "step2"; const val IMAGES = "step3"
    const val WELCOME = "welcome"; const val SUPPLIERS = "suppliers"; const val ADS = "ads"
    fun opportunity(itemId: Long) = "opp/$itemId"
    /** step 0 = continue where the product is. */
    fun journey(id: Long, step: Int = 0) = "journey/$id?step=$step"
    fun listing(id: Long) = journey(id, 0)
    fun huntSub(tab: String) = "huntsub/$tab"
    fun supplier(id: Long = 0) = "supplier/$id"
    fun catalog(storeId: Long, q: String = "") = "catalog/$storeId?q=${Uri.encode(q)}"
    fun adSpy(q: String, storeId: Long = 0) = "adspy?q=${Uri.encode(q)}&store=$storeId"
    fun order(id: Long = 0, listingId: Long = 0) = "order/$id?listing=$listingId"
    fun hunt(q: String) = "huntq?q=${Uri.encode(q)}"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Outlined.SpaceDashboard),
    Tab(Routes.HUNT, "1 Hunt", Icons.Outlined.Search),
    Tab(Routes.DETAILS, "2 Details", Icons.Outlined.EditNote),
    Tab(Routes.IMAGES, "3 Images", Icons.Outlined.PhotoCamera),
    Tab(Routes.STORE, "4 Market", Icons.Outlined.Storefront)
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
            composable(Routes.HUNT) { HuntScreen(nav, "") }
            composable("huntq?q={q}", listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" })) { HuntScreen(nav, it.arguments?.getString("q").orEmpty()) }
            composable(Routes.STORE) { StoreScreen(nav) }
            composable(Routes.DETAILS) { StepListScreen(nav, 2) }
            composable(Routes.IMAGES) { StepListScreen(nav, 3) }
            composable("huntsub/{tab}", listOf(navArgument("tab") { type = NavType.StringType })) { HuntSubScreen(nav, it.arguments?.getString("tab").orEmpty()) }
            composable("journey/{id}?step={step}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("step") { type = NavType.IntType; defaultValue = 0 })) {
                JourneyScreen(nav, it.arguments?.getLong("id") ?: 0, it.arguments?.getInt("step") ?: 0)
            }
            composable(Routes.ORDERS) { OrdersScreen(nav) }
            composable(Routes.PROFILE) { ProfileScreen(nav) }
            composable(Routes.SUPPLIERS) { SuppliersScreen(nav) }
            composable(Routes.ADS) { AdsScreen(nav) }
            composable("opp/{id}", listOf(navArgument("id") { type = NavType.LongType })) { OpportunityScreen(nav, it.arguments?.getLong("id") ?: 0) }
            composable("supplier/{id}", listOf(navArgument("id") { type = NavType.LongType })) { SupplierEditScreen(nav, it.arguments?.getLong("id") ?: 0) }
            composable("catalog/{id}?q={q}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("q") { type = NavType.StringType; defaultValue = "" })) {
                CatalogScreen(nav, it.arguments?.getLong("id") ?: 0, it.arguments?.getString("q").orEmpty())
            }
            composable("adspy?q={q}&store={store}", listOf(navArgument("q") { type = NavType.StringType; defaultValue = "" }, navArgument("store") { type = NavType.LongType; defaultValue = 0L })) {
                AdSpyScreen(nav, it.arguments?.getString("q").orEmpty(), it.arguments?.getLong("store") ?: 0)
            }
            composable("order/{id}?listing={listing}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("listing") { type = NavType.LongType; defaultValue = 0L })) {
                OrderEditScreen(nav, it.arguments?.getLong("id") ?: 0, it.arguments?.getLong("listing") ?: 0)
            }
        }
    }
}

@Composable
private fun BottomBar(current: String?, onTab: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Navy2).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        tabs.forEach { t ->
            val sel = t.route == current
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onTab(t.route) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) Gold.copy(alpha = 0.16f) else Navy2).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Icon(t.icon, t.label, tint = if (sel) Gold else Muted)
                }
                Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) Gold else Muted)
            }
        }
    }
}
