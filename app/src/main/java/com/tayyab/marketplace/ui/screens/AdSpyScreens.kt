package com.tayyab.marketplace.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.data.Ad
import com.tayyab.marketplace.data.CapturedAd
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.coroutines.resume

object AdLibrary {
    fun keywordUrl(q: String, country: String = "PK") = "https://www.facebook.com/ads/library/?active_status=active&ad_type=all&country=$country&is_targeted_country=false&media_type=all&q=${Uri.encode(q)}&search_type=keyword_unordered"
    fun adUrl(id: String) = "https://www.facebook.com/ads/library/?id=$id"

    /** Reads the ad cards visible on the Ad Library page (what a person sees). */
    const val CAPTURE_JS = """
(function(){
  var out=[]; var seen={};
  var nodes=document.querySelectorAll('span,div');
  for (var i=0;i<nodes.length;i++){
    var n=nodes[i]; var t=n.textContent||'';
    if (t.length>90 || t.indexOf('Library ID')<0) continue;
    var m=t.match(/Library ID:?\s*(\d{6,})/i); if(!m) continue;
    var id=m[1]; if(seen[id]) continue; seen[id]=1;
    var card=n, best=n;
    for (var k=0;k<16 && card.parentElement;k++){
      card=card.parentElement;
      var cnt=((card.innerText||'').match(/Library ID/gi)||[]).length;
      if (cnt>1) break; best=card;
    }
    var text=(best.innerText||'').trim();
    var started=''; var sm=text.match(/Started running on ([^\n]+)/i); if(sm) started=sm[1].trim();
    var page=''; var a=best.querySelector('a[href*="facebook.com/"]'); if(a) page=(a.innerText||'').trim().split('\n')[0];
    var img='', area=0, imgs=best.querySelectorAll('img');
    for (var j=0;j<imgs.length;j++){
      var im=imgs[j]; var w=im.naturalWidth||im.width, h=im.naturalHeight||im.height;
      if (w<120 && im.width<90) continue;
      if (w*h>area){ area=w*h; img=im.currentSrc||im.src; }
    }
    if(!img){ var v=best.querySelector('video'); if(v && v.poster) img=v.poster; }
    out.push({id:id, text:text.substring(0,1800), img:img, started:started, page:page});
  }
  return JSON.stringify(out);
})();
"""

    fun parse(r: String?): List<CapturedAd> {
        if (r.isNullOrBlank() || r == "null") return emptyList()
        return runCatching {
            val s = JSONTokener(r).nextValue() as? String ?: r
            val arr = JSONArray(s)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CapturedAd(o.optString("id"), clean(o.optString("text")), o.optString("img"), o.optString("started"), o.optString("page"))
            }
        }.getOrElse { emptyList() }
    }

    fun clean(text: String): String = text.lines().map { it.trim() }.filter { l ->
        l.isNotEmpty() && !l.startsWith("Library ID", true) && !l.equals("Active", true) && !l.equals("Sponsored", true) && !l.startsWith("Platforms", true) &&
            !l.startsWith("See ad details", true) && !l.startsWith("See summary details", true) && !l.startsWith("This ad has multiple versions", true) &&
            !l.equals("Open Dropdown", true) && !l.startsWith("Started running on", true)
    }.joinToString("\n")
}

private suspend fun WebView.eval(js: String): String? = suspendCancellableCoroutine { c -> evaluateJavascript(js) { r -> if (c.isActive) c.resume(r) } }

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdSpyScreen(nav: NavHostController, query: String, country: String, storeId: Long) {
    Page("Meta Ads: $query", "Ad Library • $country • active ads", onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { nav.navigate(Routes.ADS) }) { Icon(Icons.Outlined.Collections, "Saved", tint = Gold) } }) { pad ->
        AdLibraryPanel(query, country, storeId, Modifier.fillMaxSize().padding(pad))
    }
}

/** The real Meta Ad Library page inside the app + capture / auto-scan bar. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdLibraryPanel(query: String, country: String, storeId: Long, modifier: Modifier) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>("Ads load ho rahe hain… pehli dafa Facebook login maang sakta hai.") }
    var busy by remember { mutableStateOf(false) }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }
    LaunchedEffect(query, country) { if (query.isNotBlank()) web?.loadUrl(AdLibrary.keywordUrl(query, country)) }

    suspend fun capture(): Int {
        val w = web ?: return -1
        val list = AdLibrary.parse(w.eval(AdLibrary.CAPTURE_JS))
        if (list.isEmpty()) return -1
        return app.repo.saveAds(query, storeId.takeIf { it > 0 }, list)
    }

    Column(modifier) {
        if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth(), color = Gold, trackColor = Line)
        AndroidView(factory = { c ->
            CookieManager.getInstance().setAcceptCookie(true)
            WebView(c).apply {
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true; settings.useWideViewPort = true
                webChromeClient = object : WebChromeClient() { override fun onProgressChanged(v: WebView?, p: Int) { progress = p } }
                webViewClient = WebViewClient()
                loadUrl(AdLibrary.keywordUrl(query.ifBlank { "air fryer" }, country))
                web = this
            }
        }, modifier = Modifier.weight(1f).fillMaxWidth())
        Column(Modifier.fillMaxWidth().background(Navy2).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            status?.let { Text(it, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 2) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("Save ads", Modifier.weight(1f), Icons.Outlined.CenterFocusStrong, enabled = !busy) {
                    busy = true
                    scope.launch {
                        val n = capture()
                        status = when { n < 0 -> "Ads nahi mile — page load hone dein phir dobara."; n == 0 -> "Ye ads pehle se save hain."; else -> "$n naye ads save ✓ (din ke hisab se winners)" }
                        busy = false
                    }
                }
                GoldButton(if (busy) "Chal raha hai…" else "Auto scan", Modifier.weight(1f), Icons.Outlined.AutoAwesome, enabled = !busy) {
                    busy = true
                    scope.launch {
                        var total = 0
                        for (r in 1..8) {
                            status = "Scroll + save $r/8…"
                            val n = capture(); if (n > 0) total += n
                            web?.eval("window.scrollBy(0, window.innerHeight*1.6); 1;")
                            delay(1800)
                        }
                        status = "Mukammal: $total naye ads save. \"Winners\" mein dekhein."
                        busy = false
                    }
                }
            }
        }
    }
}

@Composable
fun AdsScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val ads by app.repo.ads().collectAsState(initial = emptyList())
    var sort by remember { mutableStateOf("days") }
    val shown = when (sort) { "new" -> ads.sortedByDescending { it.capturedAt }; "match" -> ads.sortedByDescending { if (it.matchedItemId != null) 1 else 0 }; else -> ads.sortedByDescending { it.daysRunning } }
    Page("Saved FB ads", "${ads.size} ads • zyada din = winning product", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ChipRow(listOf("days" to "Sab se purane (winners)", "match" to "Supplier match", "new" to "Naye"), sort) { sort = it } }
            if (ads.isEmpty()) item { Empty("Koi ad save nahi", "Hunt → FB Ads se keyword kholein aur \"Auto scan\" dabayein.", Icons.Outlined.Campaign) }
            items(shown, key = { it.id }) { a -> AdCard(a, nav,
                onStar = { scope.launch { app.repo.updateAd(a.copy(starred = !a.starred)) } },
                onDelete = { scope.launch { app.repo.deleteAd(a) } },
                onOpen = { ctx.openUrl(AdLibrary.adUrl(a.libraryId)) }) }
        }
    }
}

@Composable
private fun AdCard(a: Ad, nav: NavHostController, onStar: () -> Unit, onDelete: () -> Unit, onOpen: () -> Unit) {
    var more by remember { mutableStateOf(false) }
    Glass(padding = 12.dp, highlight = a.daysRunning >= 14) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.page.ifBlank { a.query }, color = Ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(if (a.started.isNotBlank()) "Shuru: ${a.started}" else "ID ${a.libraryId}", color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Tag("${a.daysRunning} din chal raha", when { a.daysRunning >= 14 -> Green; a.daysRunning >= 7 -> Gold; else -> Muted })
            IconButton(onClick = onStar) { Icon(if (a.starred) Icons.Outlined.Star else Icons.Outlined.StarBorder, null, tint = if (a.starred) Gold else Muted) }
        }
        if (a.imageUrl.isNotBlank()) {
            AsyncImage(a.imageUrl, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).clip(RoundedCornerShape(14.dp)).background(Color.White))
            Gap(6.dp)
        }
        Text(a.text, color = Ink, style = MaterialTheme.typography.bodySmall, maxLines = if (more) 40 else 4, overflow = TextOverflow.Ellipsis)
        if (a.text.length > 200) TextButton(onClick = { more = !more }) { Text(if (more) "Kam" else "Poora text", color = Gold) }
        Gap(6.dp)
        Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            a.matchedItemId?.let { id -> GoldButton("Supplier price", icon = Icons.Outlined.Link) { nav.navigate(Routes.trendForItem(id)) } }
            GhostButton("Library", icon = Icons.Outlined.TravelExplore) { nav.navigate(Routes.trends(a.modelKey.split(' ').firstOrNull()?.ifBlank { null } ?: a.query)) }
            GhostButton("FB", icon = Icons.Outlined.OpenInNew, onClick = onOpen)
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, null, tint = Muted) }
        }
    }
}
