package com.tayyab.marketplace

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.tayyab.marketplace.ui.AppRoot
import com.tayyab.marketplace.ui.LocalApp
import com.tayyab.marketplace.ui.Routes
import com.tayyab.marketplace.ui.theme.CeoTheme
import com.tayyab.marketplace.work.Notifier

class MainActivity : ComponentActivity() {
    private var deepLink by mutableStateOf<String?>(null)
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = androidx.activity.SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE)
        )
        if (savedInstanceState == null) read(intent)
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("autoScan", false) == true) (application as MarketApp).debugAutoScan = true
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        val app = application as MarketApp
        setContent {
            CompositionLocalProvider(LocalApp provides app) {
                CeoTheme { AppRoot(deepLink) { deepLink = null } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(i: Intent?) {
        if (i == null) return
        val l = i.getLongExtra(Notifier.EXTRA_LISTING, 0L)
        val it = i.getLongExtra(Notifier.EXTRA_ITEM, 0L)
        deepLink = when {
            l > 0 -> Routes.listing(l)
            it > 0 -> Routes.trendForItem(it)
            else -> deepLink
        }
    }
}
