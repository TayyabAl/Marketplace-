package com.tayyab.marketplace.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.intel.PosterEntity
import com.tayyab.marketplace.intel.PosterFormat
import com.tayyab.marketplace.media.BgRemover
import com.tayyab.marketplace.media.BgResult
import com.tayyab.marketplace.media.PosterSpec
import com.tayyab.marketplace.media.PosterTemplates
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.Negative
import com.tayyab.marketplace.ui.theme.Positive
import com.tayyab.marketplace.ui.theme.Warning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Data handed to Poster Studio from an ad, a deal or a notification. */
data class PosterSeed(
    val title: String = "",
    val subtitle: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val imageRef: String = ""
)

/** Rendering, saving and sharing of posters (used by the studio and by batch refresh). */
object PosterOps {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BIZ = "com.whatsapp.w4b"
    const val FACEBOOK = "com.facebook.katana"
    const val CANVA = "com.canva.editor"

    fun spec(app: MarketApp, p: PosterEntity, format: String = p.format): PosterSpec {
        val s = app.settings.current
        return PosterSpec(
            format = format, template = p.template, title = p.title, subtitle = p.subtitle, price = p.price, oldPrice = p.oldPrice,
            badge = p.badge, bullets = p.bullets.lines().map { it.trim() }.filter { it.isNotEmpty() },
            business = s.businessName, phone = s.phone,
            footer = listOf(s.city, s.deliveryText).filter { it.isNotBlank() }.joinToString(" • ")
        )
    }

    suspend fun productBitmap(app: MarketApp, ref: String, cutout: Boolean): Bitmap? = withContext(Dispatchers.IO) {
        if (ref.isBlank()) return@withContext null
        val b = app.images.load(ref, 1100) ?: return@withContext null
        if (!cutout) return@withContext b
        when (val r = BgRemover.cutout(b)) {
            is BgResult.Ok -> runCatching { app.scenes.trim(r.cutout) }.getOrDefault(r.cutout)
            is BgResult.Fail -> b
        }
    }

    /** Renders [p] at full size and saves it to app storage + phone gallery. */
    suspend fun renderToFile(app: MarketApp, p: PosterEntity, product: Bitmap?, format: String = p.format, toGallery: Boolean = true): File =
        withContext(Dispatchers.Default) {
            val bmp = app.posters.render(spec(app, p, format), product, 1f)
            val name = "poster_${format.lowercase()}_${p.title.take(24)}_${System.currentTimeMillis()}"
            val f = app.images.saveJpeg(bmp, name)
            bmp.recycle()
            if (toGallery) withContext(Dispatchers.IO) { runCatching { app.images.toGallery(f, "Marketplace360/Posters") } }
            f
        }

    fun installed(ctx: Context, pkg: String): Boolean = ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    fun share(app: MarketApp, ctx: Context, files: List<File>, pkg: String?, caption: String?) {
        val uris = ArrayList(files.map { app.images.shareUri(it) })
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        i.type = "image/jpeg"
        if (!caption.isNullOrBlank()) i.putExtra(Intent.EXTRA_TEXT, caption)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (pkg != null && installed(ctx, pkg)) { i.setPackage(pkg); ctx.startActivity(i) }
            else ctx.startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            ctx.startActivity(Intent.createChooser(i.setPackage(null), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun caption(app: MarketApp, p: PosterEntity): String {
        val s = app.settings.current
        return buildString {
            append(p.title)
            if (p.price != null) append("\nPrice: ${Money.format(p.price)}")
            if (p.oldPrice != null && p.price != null && p.oldPrice > p.price) append(" (pehle ${Money.format(p.oldPrice)})")
            if (s.deliveryText.isNotBlank()) append("\n${s.deliveryText}")
            if (s.phone.isNotBlank()) append("\nWhatsApp: ${s.phone}")
        }
    }

    /** New price for a saved poster: my product's price, or just below the competitor. */
    suspend fun latestPrice(app: MarketApp, p: PosterEntity): Long? {
        p.productId?.let { id -> app.repo.getProduct(id)?.myPrice?.let { return it } }
        p.rivalProductId?.let { id ->
            val rp = app.intel.getProduct(id) ?: return null
            val price = rp.price ?: return null
            val step = app.settings.current.undercutStep
            return if (step in 1 until price) price - step else price
        }
        return null
    }
}

// =====================================================================
// POSTER STUDIO
// =====================================================================

@Composable
fun PosterStudioScreen(nav: NavHostController, productId: Long, rivalProductId: Long, posterId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()

    var loaded by remember { mutableStateOf(false) }
    var existing by remember { mutableStateOf<PosterEntity?>(null) }
    var format by remember { mutableStateOf(PosterFormat.STATUS) }
    var template by remember { mutableStateOf(s.posterTemplate) }
    var title by remember { mutableStateOf("") }
    var subtitle by remember { mutableStateOf("") }
    var priceTxt by remember { mutableStateOf("") }
    var oldTxt by remember { mutableStateOf("") }
    var badge by remember { mutableStateOf(s.posterBadge) }
    var bullets by remember { mutableStateOf("") }
    var imageRef by remember { mutableStateOf("") }
    var images by remember { mutableStateOf(listOf<String>()) }
    var cutout by remember { mutableStateOf(false) }
    var updateProduct by remember { mutableStateOf(true) }
    var productPrice by remember { mutableStateOf<Long?>(null) }
    var banner by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var productBmp by remember { mutableStateOf<Bitmap?>(null) }
    var imgBusy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val seed = app.posterSeed.also { app.posterSeed = null }
        val imgs = LinkedHashSet<String>()
        if (posterId > 0) app.intel.poster(posterId)?.let { p ->
            existing = p; format = p.format; template = p.template; title = p.title; subtitle = p.subtitle
            priceTxt = Money.toEditText(p.price); oldTxt = Money.toEditText(p.oldPrice); badge = p.badge; bullets = p.bullets
            imageRef = p.imageRef; cutout = p.cutout
            if (p.imageRef.isNotBlank()) imgs += p.imageRef
            if (p.outdated) PosterOps.latestPrice(app, p)?.let { np ->
                if (np != p.price) { priceTxt = Money.toEditText(np); banner = "Price badal gayi hai — nayi price ${Money.format(np)} laga di. Save dabayein." }
            }
        }
        val pid = if (posterId > 0) existing?.productId ?: 0 else productId
        val rpid = if (posterId > 0) existing?.rivalProductId ?: 0 else rivalProductId
        if (pid > 0) app.repo.getProduct(pid)?.let { p ->
            productPrice = p.myPrice
            imgs += p.imageList
            if (posterId == 0L) {
                title = p.title; subtitle = listOf(p.brand, p.model).filter { it.isNotBlank() }.joinToString(" • ")
                priceTxt = Money.toEditText(p.myPrice)
                bullets = p.specList.take(3).joinToString("\n") { "${it.first}: ${it.second}" }
                    .ifBlank { listOf("Cash on Delivery", s.deliveryText).filter { it.isNotBlank() }.joinToString("\n") }
                val sug = runCatching { app.intel.suggest(pid) }.getOrNull()
                if (rpid > 0 && sug?.suggested != null && sug.suggested != p.myPrice) {
                    priceTxt = Money.toEditText(sug.suggested)
                    banner = "${sug.marketLowStore} ab ${Money.format(sug.marketLow)} par hai. Mashwara: ${Money.format(sug.suggested)}" +
                        (sug.profitAtSuggested?.let { " (profit ${Money.format(it)})" } ?: "") + " — zarurat ho to badal dein."
                }
            }
        }
        if (rpid > 0) app.intel.getProduct(rpid)?.let { rp ->
            if (rp.imageUrl.isNotBlank()) imgs += rp.imageUrl
            if (posterId == 0L && pid == 0L) {
                title = rp.title; subtitle = rp.brand
                val price = rp.price
                if (price != null) {
                    val step = s.undercutStep
                    val mine = if (step in 1 until price) price - step else price
                    priceTxt = Money.toEditText(mine)
                    banner = "Competitor price ${Money.format(price)} — aap ki price ${Money.format(mine)} rakhi hai (${Money.format(price - mine)} kam). Apni cost check kar lein."
                }
                bullets = listOf("Cash on Delivery", s.deliveryText).filter { it.isNotBlank() }.joinToString("\n")
            }
        }
        seed?.let { sd ->
            if (sd.title.isNotBlank() && title.isBlank()) title = sd.title
            if (sd.subtitle.isNotBlank() && subtitle.isBlank()) subtitle = sd.subtitle
            if (sd.price != null && priceTxt.isBlank()) priceTxt = Money.toEditText(sd.price)
            if (sd.oldPrice != null && oldTxt.isBlank()) oldTxt = Money.toEditText(sd.oldPrice)
            if (sd.imageRef.isNotBlank()) imgs.add(sd.imageRef)
        }
        if (bullets.isBlank()) bullets = listOf("Cash on Delivery", s.deliveryText).filter { it.isNotBlank() }.joinToString("\n")
        images = imgs.toList()
        if (imageRef.isBlank()) imageRef = images.firstOrNull().orEmpty()
        loaded = true
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ref = withContext(Dispatchers.IO) { app.images.importPicked(uri) }
            if (ref != null) { images = listOf(ref) + images; imageRef = ref }
        }
    }

    // load product image (and optional AI cut-out)
    LaunchedEffect(imageRef, cutout, loaded) {
        if (!loaded) return@LaunchedEffect
        imgBusy = true
        productBmp = PosterOps.productBitmap(app, imageRef, cutout)
        imgBusy = false
    }

    fun current(): PosterEntity = (existing ?: PosterEntity()).copy(
        productId = existing?.productId ?: productId.takeIf { it > 0 },
        rivalProductId = existing?.rivalProductId ?: rivalProductId.takeIf { it > 0 },
        format = format, template = template, title = title.trim(), subtitle = subtitle.trim(),
        price = parseMoney(priceTxt), oldPrice = parseMoney(oldTxt), badge = badge.trim(), bullets = bullets.trim(),
        imageRef = imageRef, cutout = cutout, outdated = false, updatedAt = System.currentTimeMillis()
    )

    // live preview (debounced, small size for low-RAM phones)
    val specKey = listOf(format, template, title, subtitle, priceTxt, oldTxt, badge, bullets, s.businessName, s.phone).joinToString("|")
    LaunchedEffect(specKey, productBmp, loaded) {
        if (!loaded) return@LaunchedEffect
        delay(250)
        val sp = PosterOps.spec(app, current())
        val bmp = withContext(Dispatchers.Default) { app.posters.render(sp, productBmp, 0.42f) }
        preview = bmp
    }

    suspend fun saveAll(formats: List<String> = listOf(format)): List<File> {
        val p = current()
        val files = formats.map { f -> PosterOps.renderToFile(app, p, productBmp, f) }
        val id = app.intel.savePoster(p.copy(file = files.first().absolutePath))
        existing = p.copy(id = id, file = files.first().absolutePath)
        val pid = p.productId
        if (updateProduct && pid != null && p.price != null && p.price != productPrice) {
            app.repo.applyPrice(pid, p.price); productPrice = p.price
        }
        app.settings.update { it.copy(posterTemplate = template) }
        return files
    }

    fun act(label: String, block: suspend () -> Unit) {
        if (busy != null) return
        busy = label
        scope.launch { try { block() } catch (e: Exception) { ctx.toast("Masla: ${e.message?.take(80)}") } finally { busy = null } }
    }

    Screen(title = "Poster Studio", subtitle = PosterFormat.label(format), onBack = { nav.popBackStack() },
        actions = { IconButton(onClick = { nav.navigate(Routes.POSTERS) }) { Icon(Icons.Outlined.Collections, "Saved posters") } }) { pad ->
        if (!loaded) { Box(Modifier.fillMaxSize().padding(pad)) { CircularProgressIndicator(Modifier.align(Alignment.Center)) }; return@Screen }
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            banner?.let { b ->
                Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)).padding(10.dp))
            }
            // format
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PosterFormat.all.forEach { f ->
                    FilterChip(selected = format == f, onClick = { format = f }, label = {
                        Text(when (f) { PosterFormat.STATUS -> "Status 9:16"; PosterFormat.SQUARE -> "Marketplace 1:1"; else -> "Post 4:5" }, maxLines = 1)
                    }, modifier = Modifier.weight(1f))
                }
            }
            // preview
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val (fw, fh) = PosterFormat.size(format)
                val ratio = fw.toFloat() / fh
                val pv = preview
                Box(Modifier.fillMaxWidth(if (format == PosterFormat.STATUS) 0.62f else 0.9f).aspectRatio(ratio).clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.06f)),
                    contentAlignment = Alignment.Center) {
                    if (pv != null) Image(pv.asImageBitmap(), "Preview", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    if (imgBusy) CircularProgressIndicator()
                }
            }
            // templates
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PosterTemplates.all.forEach { t ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { template = t.id }) {
                        Box(Modifier.size(52.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(t.bg1), Color(t.bg2))))
                            .border(if (template == t.id) 3.dp else 1.dp, if (template == t.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(t.accent)))
                        }
                        Text(t.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            // image picker
            SCard(padding = 10.dp) {
                Text("Product photo", style = MaterialTheme.typography.titleSmall)
                Gap(6.dp)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    images.forEach { ref ->
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                            .border(if (ref == imageRef) 3.dp else 1.dp, if (ref == imageRef) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
                            .clickable { imageRef = ref }) {
                            AsyncImage(ref, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
                        }
                    }
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Icon(Icons.Outlined.AddPhotoAlternate, null); WGap(4.dp); Text("Gallery")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("AI background remove", style = MaterialTheme.typography.bodyMedium)
                        Text("Product ko kaat kar poster par lagata hai", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(cutout, { cutout = it })
                }
            }
            // texts
            Field(title, { title = it }, "Title")
            Field(subtitle, { subtitle = it }, "Brand / model (optional)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField(priceTxt, { priceTxt = it }, "Meri price", Modifier.weight(1f))
                MoneyField(oldTxt, { oldTxt = it }, "Purani price (kati hui)", Modifier.weight(1f))
            }
            Field(badge, { badge = it }, "Badge (Mega Sale, New, Limited stock…)")
            Field(bullets, { bullets = it }, "Features (har line ek)", singleLine = false, minLines = 3)
            if (productPrice != null || productId > 0 || existing?.productId != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(updateProduct, { updateProduct = it })
                    Text("Save par mere product ki price bhi ye kar do" + (productPrice?.let { " (abhi ${Money.format(it)})" } ?: ""), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (s.phone.isBlank()) Text("Tip: Settings mein apna WhatsApp number likhein — poster par aa jayega.", color = Warning, style = MaterialTheme.typography.labelSmall)

            busy?.let { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(it, style = MaterialTheme.typography.labelSmall) }

            // actions
            Button(onClick = { act("Save ho raha hai…") { saveAll(); ctx.toast("Poster gallery mein save: Pictures/Marketplace360/Posters") } },
                modifier = Modifier.fillMaxWidth(), enabled = busy == null) { Icon(Icons.Outlined.Save, null); WGap(6.dp); Text("Save (gallery)") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { act("WhatsApp…") { val f = saveAll(); PosterOps.share(app, ctx, f, if (PosterOps.installed(ctx, PosterOps.WHATSAPP)) PosterOps.WHATSAPP else PosterOps.WHATSAPP_BIZ, PosterOps.caption(app, current())) } },
                    modifier = Modifier.weight(1f), enabled = busy == null) { Text("WhatsApp") }
                FilledTonalButton(onClick = { act("Facebook…") { val f = saveAll(); PosterOps.share(app, ctx, f, PosterOps.FACEBOOK, PosterOps.caption(app, current())) } },
                    modifier = Modifier.weight(1f), enabled = busy == null) { Text("Facebook") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    act("Canva…") {
                        val f = saveAll()
                        if (PosterOps.installed(ctx, PosterOps.CANVA)) PosterOps.share(app, ctx, f, PosterOps.CANVA, null)
                        else { ctx.toast("Canva install karein — phir poster wahan edit ho sakta hai"); ctx.openExternal("https://play.google.com/store/apps/details?id=${PosterOps.CANVA}") }
                    }
                }, modifier = Modifier.weight(1f), enabled = busy == null) { Text("Canva mein edit") }
                OutlinedButton(onClick = { act("3 formats…") { val f = saveAll(PosterFormat.all); PosterOps.share(app, ctx, f, null, PosterOps.caption(app, current())) } },
                    modifier = Modifier.weight(1f), enabled = busy == null) { Text("Teeno sizes") }
            }
            OutlinedButton(onClick = {
                act("Marketplace…") {
                    saveAll(listOf(PosterFormat.SQUARE))
                    val p = current()
                    ctx.copy("Listing", PosterOps.caption(app, p))
                    ctx.openExternal("https://www.facebook.com/marketplace/create/item")
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = busy == null) {
                Icon(Icons.Outlined.Storefront, null); WGap(6.dp); Text("Marketplace listing kholo (text copy + photo gallery mein)")
            }
            Text("Figma / koi aur editor: \"Save\" ke baad poster gallery (Pictures/Marketplace360/Posters) se kholein.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// =====================================================================
// SAVED POSTERS + one-tap refresh with latest prices
// =====================================================================

@Composable
fun PostersScreen(nav: NavHostController) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val posters by app.intel.posters().collectAsState(initial = emptyList())
    val rows by app.repo.productRows().collectAsState(initial = emptyList())
    val myPrice = rows.associate { it.id to it.myPrice }
    var busy by remember { mutableStateOf<String?>(null) }

    fun isStale(p: PosterEntity): Boolean = p.outdated || (p.productId != null && myPrice[p.productId] != null && myPrice[p.productId] != p.price)

    fun refreshAll() {
        if (busy != null) return
        busy = "Shuru…"
        scope.launch {
            var n = 0
            val list = posters.filter { isStale(it) }
            list.forEachIndexed { i, p ->
                busy = "${i + 1}/${list.size}: ${p.title.take(30)}"
                runCatching {
                    val price = PosterOps.latestPrice(app, p) ?: p.price
                    val upd = p.copy(price = price, outdated = false, updatedAt = System.currentTimeMillis())
                    val bmp = PosterOps.productBitmap(app, p.imageRef, p.cutout)
                    val f = PosterOps.renderToFile(app, upd, bmp)
                    app.intel.savePoster(upd.copy(file = f.absolutePath))
                    n++
                }
            }
            busy = null
            ctx.toast(if (n == 0) "Sab posters pehle se updated hain" else "$n posters nayi price ke sath update — gallery mein")
        }
    }

    val stale = posters.count { isStale(it) }
    Screen(title = "Mere posters", subtitle = "${posters.size} saved • $stale update baqi", onBack = { nav.popBackStack() },
        floating = {
            ExtendedFloatingActionButton(onClick = { nav.navigate(Routes.posterFor()) }, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text("Naya poster") })
        }) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (stale > 0 || busy != null) item {
                SCard {
                    Text("$stale posters ki price purani hai", style = MaterialTheme.typography.titleSmall, color = Warning)
                    Text("Competitor ya aap ki price badli — ek tap mein sab posters nayi price ke sath dobara ban jayenge.", style = MaterialTheme.typography.bodySmall)
                    Gap(6.dp)
                    if (busy != null) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text(busy.orEmpty(), style = MaterialTheme.typography.labelSmall) }
                    else Button(onClick = { refreshAll() }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Outlined.Autorenew, null); WGap(6.dp); Text("Sab update karo") }
                }
            }
            if (posters.isEmpty()) item {
                EmptyState("posters", "Abhi koi poster nahi", "Kisi product, competitor item ya ad se \"Poster\" dabayein — WhatsApp Status aur Marketplace ke liye design ban jayega.",
                    icon = Icons.Outlined.Palette)
            }
            items(posters, key = { it.id }) { p ->
                SCard(onClick = { nav.navigate(Routes.posterFor(posterId = p.id)) }, padding = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 64.dp, height = 90.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.06f))) {
                            if (p.file.isNotBlank() && File(p.file).exists()) AsyncImage(File(p.file), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        WGap(10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("${PosterFormat.label(p.format)} • ${PosterTemplates.byId(p.template).name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(money(p.price), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            if (isStale(p)) Pill("Price update baqi", Warning) else Pill("Updated", Positive)
                        }
                        Column {
                            IconButton(onClick = {
                                if (p.file.isNotBlank() && File(p.file).exists()) PosterOps.share(app, ctx, listOf(File(p.file)), null, PosterOps.caption(app, p))
                                else ctx.toast("Pehle poster kholein aur Save karein")
                            }) { Icon(Icons.Outlined.Share, "Share") }
                            IconButton(onClick = { scope.launch { app.intel.deletePoster(p) } }) { Icon(Icons.Outlined.Delete, "Delete", tint = Negative) }
                        }
                    }
                }
            }
            item { Gap(70.dp) }
        }
    }
}
