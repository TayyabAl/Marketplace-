package com.tayyab.marketplace.ui.screens

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.intel.AdEntity
import com.tayyab.marketplace.intel.CapturedAd
import com.tayyab.marketplace.intel.RivalEntity
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.Positive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONArray
import org.json.JSONTokener
import kotlin.coroutines.resume

object AdLibrary {
    fun url(r: RivalEntity): String {
        val base = "https://www.facebook.com/ads/library/?active_status=active&ad_type=all&country=PK&is_targeted_country=false&media_type=all"
        return if (r.fbPageId.isNotBlank()) "$base&search_type=page&view_all_page_id=${r.fbPageId.trim()}"
        else "$base&q=${Uri.encode(r.adQuery.ifBlank { r.name })}&search_type=keyword_unordered"
    }

    fun adUrl(libraryId: String) = "https://www.facebook.com/ads/library/?id=$libraryId"

    /** Reads the ad cards that are visible on the Ad Library page (as a person would see them). */
    const val CAPTURE_JS = """
(function(){
  var out=[]; var seen={};
  var nodes=document.querySelectorAll('span,div');
  for (var i=0;i<nodes.length;i++){
    var n=nodes[i];
    var t=n.textContent||'';
    if (t.length>90 || t.indexOf('Library ID')<0) continue;
    var m=t.match(/Library ID:?\s*(\d{6,})/i);
    if(!m) continue;
    var id=m[1]; if(seen[id]) continue; seen[id]=1;
    var card=n, best=n;
    for (var k=0;k<16 && card.parentElement;k++){
      card=card.parentElement;
      var txt=card.innerText||'';
      var cnt=(txt.match(/Library ID/gi)||[]).length;
      if (cnt>1) break;
      best=card;
    }
    var text=(best.innerText||'').trim();
    var started=''; var sm=text.match(/Started running on ([^\n]+)/i); if(sm) started=sm[1].trim();
    var img='', area=0, imgs=best.querySelectorAll('img');
    for (var j=0;j<imgs.length;j++){
      var im=imgs[j]; var w=im.naturalWidth||im.width, h=im.naturalHeight||im.height;
      if (w<120 && im.width<90) continue;
      if (w*h>area){ area=w*h; img=im.currentSrc||im.src; }
    }
    if(!img){ var v=best.querySelector('video'); if(v && v.poster) img=v.poster; }
    out.push({id:id, text:text.substring(0,1800), img:img, started:started});
  }
  return JSON.stringify(out);
})();
"""

    fun parse(jsResult: String?): List<CapturedAd> {
        if (jsResult.isNullOrBlank() || jsResult == "null") return emptyList()
        return runCatching {
            val s = JSONTokener(jsResult).nextValue() as? String ?: jsResult
            val arr = JSONArray(s)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                CapturedAd(o.optString("id"), clean(o.optString("text")), o.optString("img"), o.optString("started"))
            }
        }.getOrElse { emptyList() }
    }

    /** Drops Ad Library UI words from the card text, keeps the ad copy. */
    fun clean(text: String): String = text.lines().map { it.trim() }.filter { l ->
        l.isNotEmpty() && !l.startsWith("Library ID", true) && !l.equals("Active", true) && !l.equals("Sponsored", true) &&
            !l.startsWith("Platforms", true) && !l.equals("See ad details", true) && !l.equals("See summary details", true) &&
            !l.startsWith("This ad has multiple versions", true) && !l.equals("Open Dropdown", true) && !l.startsWith("Started running on", true)
    }.joinToString("\n")
}

private suspend fun WebView.eval(js: String): String? = suspendCancellableCoroutine { c ->
    evaluateJavascript(js) { r -> if (c.isActive) c.resume(r) }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AdSpyScreen(nav: NavHostController, rivalId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rival by remember { app.intel.rival(rivalId) }.collectAsState(initial = null)
    var web by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var pageIdFound by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val r = rival

    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }
    DisposableEffect(Unit) { onDispose { web?.destroy() } }

    suspend fun captureOnce(): Int {
        val w = web ?: return 0
        val list = AdLibrary.parse(w.eval(AdLibrary.CAPTURE_JS))
        if (list.isEmpty()) return -1
        return app.intel.saveAds(rivalId, list)
    }

    Screen(
        title = "Ad Spy — ${r?.name.orEmpty()}",
        subtitle = "Meta Ad Library (Pakistan, active ads)",
        onBack = { nav.popBackStack() },
        actions = {
            IconButton(onClick = { web?.reload() }) { Icon(Icons.Outlined.Refresh, "Reload") }
            IconButton(onClick = { nav.navigate(Routes.ads(rivalId)) }) { Icon(Icons.Outlined.Collections, "Saved ads") }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            if (progress in 1..99) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
            if (r != null) {
                AndroidView(
                    factory = { c ->
                        CookieManager.getInstance().setAcceptCookie(true)
                        WebView(c).apply {
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) { progress = newProgress }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    val id = url?.let { Regex("view_all_page_id=(\\d+)").find(it)?.groupValues?.get(1) }
                                    pageIdFound = if (id != null && id != r.fbPageId) id else null
                                }
                            }
                            loadUrl(AdLibrary.url(r))
                            web = this
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            } else Box(Modifier.weight(1f))
            Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    status?.let { Text(it, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    pageIdFound?.let { pid ->
                        OutlinedButton(onClick = {
                            scope.launch {
                                r?.let { app.intel.saveRival(it.copy(fbPageId = pid)) }
                                pageIdFound = null
                                ctx.toast("Page ID save — ab sirf isi page ke ads khulenge")
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Ye page ${r?.name} ka hai — save karo") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            if (busy) return@Button
                            busy = true
                            scope.launch {
                                val n = captureOnce()
                                status = when {
                                    n < 0 -> "Screen par ads nahi mile. Page load hone dein (zarurat ho to Facebook login karein) phir dobara."
                                    n == 0 -> "Ye ads pehle se save hain."
                                    else -> "$n naye ads save hue ✓"
                                }
                                busy = false
                            }
                        }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Ads capture") }
                        FilledTonalButton(onClick = {
                            if (busy) return@FilledTonalButton
                            busy = true
                            scope.launch {
                                var total = 0
                                for (round in 1..8) {
                                    status = "Scroll + capture $round/8…"
                                    val n = captureOnce()
                                    if (n > 0) total += n
                                    web?.eval("window.scrollBy(0, window.innerHeight*1.6); 1;")
                                    delay(1800)
                                }
                                status = "Auto capture mukammal: $total naye ads"
                                busy = false
                            }
                        }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Auto scroll + capture") }
                    }
                }
            }
        }
    }
}

@Composable
fun AdsScreen(nav: NavHostController, rivalId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val rivals by app.intel.rivals().collectAsState(initial = emptyList())
    var filter by remember { mutableLongStateOf(rivalId) }
    val ads by remember(filter) { app.intel.ads(filter) }.collectAsState(initial = emptyList())
    val names = rivals.associate { it.id to it.name }
    Screen(title = "Competitor ads", subtitle = "${ads.size} ads saved", onBack = { nav.popBackStack() }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = filter == 0L, onClick = { filter = 0L }, label = { Text("Sab") })
                    rivals.forEach { r -> FilterChip(selected = filter == r.id, onClick = { filter = r.id }, label = { Text(r.name) }) }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rivals.forEach { r ->
                        AssistChip(onClick = { nav.navigate(Routes.adSpy(r.id)) }, label = { Text("${r.name} ke ads kholo") },
                            leadingIcon = { Icon(Icons.Outlined.Campaign, null) })
                    }
                }
            }
            if (ads.isEmpty()) item {
                EmptyState("ads", "Abhi koi ad save nahi",
                    "Upar kisi competitor ke ads kholein, page load hone dein aur \"Auto scroll + capture\" dabayein. App har ad ka model number nikal kar us ki website price se match karega.",
                    icon = Icons.Outlined.Campaign)
            }
            items(ads, key = { it.id }) { a -> AdCard(a, names[a.rivalId].orEmpty(), nav,
                onStar = { scope.launch { app.intel.updateAd(a.copy(starred = !a.starred)) } },
                onDelete = { scope.launch { app.intel.deleteAd(a) } },
                onOpen = { ctx.openExternal(AdLibrary.adUrl(a.libraryId)) }) }
        }
    }
}

@Composable
private fun AdCard(a: AdEntity, store: String, nav: NavHostController, onStar: () -> Unit, onDelete: () -> Unit, onOpen: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val app = LocalApp.current
    val ctx = LocalContext.current
    SCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(store, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            IconButton(onClick = onStar) { Icon(if (a.starred) Icons.Outlined.Star else Icons.Outlined.StarBorder, "Star", tint = if (a.starred) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant) }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Delete") }
        }
        if (a.imageUrl.isNotBlank()) {
            AsyncImage(a.imageUrl, null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)).background(Color.White))
            Gap(6.dp)
        }
        Text(a.text, style = MaterialTheme.typography.bodySmall, maxLines = if (expanded) 40 else 5, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.then(Modifier))
        if (a.text.lines().size > 5 || a.text.length > 300) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Kam" else "Poora text") }
        Text(listOfNotNull(a.started.ifBlank { null }?.let { "Shuru: $it" }, "ID ${a.libraryId}").joinToString(" • "),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (a.modelKey.isNotBlank()) {
            Gap(4.dp)
            Wrap { a.modelKey.split(' ').take(4).forEach { Pill(it) } }
        }
        Gap(6.dp)
        Wrap {
            a.matchedRivalProductId?.let { id ->
                FilledTonalButton(onClick = { nav.navigate(Routes.rivalItem(id)) }) { Icon(Icons.Outlined.Link, null); WGap(4.dp); Text("Website price") }
            }
            OutlinedButton(onClick = { nav.navigate(Routes.compare(a.modelKey.split(' ').firstOrNull()?.ifBlank { null } ?: a.text.lineSequence().firstOrNull().orEmpty().take(60))) }) { Text("Compare") }
            OutlinedButton(onClick = {
                app.posterSeed = PosterSeed(title = a.text.lineSequence().firstOrNull { it.length > 8 }.orEmpty().take(70), imageRef = a.imageUrl)
                nav.navigate(Routes.posterFor(productId = a.myProductId ?: 0, rivalProductId = a.matchedRivalProductId ?: 0))
            }) { Text("Poster") }
            OutlinedButton(onClick = onOpen) { Text("FB par dekho") }
            TextButton(onClick = { ctx.copy("Ad text", a.text) }) { Text("Copy") }
        }
        if (a.myProductId != null) Pill("Aap bhi ye bechte hain", Positive)
    }
}
