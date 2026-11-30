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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.tayyab.marketplace.ui.AppRoot
import com.tayyab.marketplace.ui.LocalApp
import com.tayyab.marketplace.ui.theme.MarketTheme
import com.tayyab.marketplace.work.Notifier

class MainActivity : ComponentActivity() {

    private var sharedText by mutableStateOf<String?>(null)
    private var openProduct by mutableStateOf<Long?>(null)
    private var openSales by mutableStateOf(false)
    private var deepLink by mutableStateOf<String?>(null)

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) readIntent(intent)
        val app = application as MarketApp
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)

        setContent {
            val settings by app.settings.state.collectAsState()
            CompositionLocalProvider(LocalApp provides app, com.tayyab.marketplace.ui.LocalLang provides settings.uiLanguage) {
                MarketTheme(settings.theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AppRoot(sharedText = sharedText, openProduct = openProduct, openSales = openSales, deepLink = deepLink,
                            onConsumed = { sharedText = null; openProduct = null; openSales = false; deepLink = null })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        if (intent == null) return
        val pid = intent.getLongExtra(Notifier.EXTRA_PRODUCT, 0L)
        if (pid > 0) openProduct = pid
        if (intent.getBooleanExtra("openSales", false)) openSales = true
        val w = com.tayyab.marketplace.work.IntelNotifier
        val rp = intent.getLongExtra(w.EXTRA_RIVAL_PRODUCT, 0L)
        val posterP = intent.getLongExtra(w.EXTRA_POSTER_PRODUCT, 0L)
        val posterR = intent.getLongExtra(w.EXTRA_POSTER_RIVAL, 0L)
        when {
            posterP > 0 -> deepLink = com.tayyab.marketplace.ui.Routes.posterFor(productId = posterP)
            posterR > 0 -> deepLink = com.tayyab.marketplace.ui.Routes.posterFor(rivalProductId = posterR)
            rp > 0 -> deepLink = com.tayyab.marketplace.ui.Routes.rivalItem(rp)
            intent.getBooleanExtra(w.EXTRA_OPEN_INTEL, false) -> deepLink = com.tayyab.marketplace.ui.Routes.INTEL
        }
        if (intent.action == Intent.ACTION_SEND) {
            sharedText = listOfNotNull(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT)).joinToString("\n").ifBlank { null }
        }
    }
}
