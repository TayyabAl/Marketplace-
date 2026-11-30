package com.tayyab.marketplace.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.engine.CopyWriter
import com.tayyab.marketplace.media.BgRemover
import com.tayyab.marketplace.media.BgResult
import com.tayyab.marketplace.media.PosterFormat
import com.tayyab.marketplace.media.PosterSpec
import com.tayyab.marketplace.media.PosterTemplates
import com.tayyab.marketplace.media.VideoSpec
import com.tayyab.marketplace.ui.*
import com.tayyab.marketplace.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Trims transparent edges of an AI cut-out so the product fills the frame. */
private fun trim(b: Bitmap): Bitmap {
    val w = b.width; val h = b.height
    val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h)
    var l = w; var t = h; var r = -1; var bt = -1
    for (y in 0 until h) for (x in 0 until w) if ((px[y * w + x] ushr 24) > 16) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > bt) bt = y }
    if (r < l || bt < t) return b
    return Bitmap.createBitmap(b, l, t, r - l + 1, bt - t + 1)
}

private suspend fun productBitmap(app: MarketApp, ref: String, cutout: Boolean): Bitmap? = withContext(Dispatchers.IO) {
    if (ref.isBlank()) return@withContext null
    val b = app.images.load(ref, 1100) ?: return@withContext null
    if (!cutout) return@withContext b
    when (val r = BgRemover.cutout(b)) { is BgResult.Ok -> runCatching { trim(r.cutout) }.getOrDefault(r.cutout); is BgResult.Fail -> b }
}

@Composable
fun StudioScreen(nav: NavHostController, listingId: Long) {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    val l0 by remember { app.repo.listing(listingId) }.collectAsState(initial = null)
    var mode by remember { mutableStateOf("poster") }
    var format by remember { mutableStateOf(PosterFormat.STATUS) }
    var template by remember { mutableStateOf(s.posterTemplate) }
    var badge by remember { mutableStateOf("Mega Sale") }
    var imageRef by remember { mutableStateOf("") }
    var cutout by remember { mutableStateOf(false) }
    var product by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var imgBusy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var videoPath by remember { mutableStateOf<String?>(null) }
    val l = l0

    LaunchedEffect(l?.id) { if (l != null && imageRef.isBlank()) { imageRef = l.mainImage.orEmpty(); videoPath = l.videoFile.ifBlank { null } } }
    LaunchedEffect(imageRef, cutout) { imgBusy = true; product = productBitmap(app, imageRef, cutout); imgBusy = false }

    fun spec(l: Listing, f: String) = PosterSpec(
        format = f, template = template, title = l.title, subtitle = listOf(l.brand, l.model).filter { it.isNotBlank() }.joinToString(" • "),
        price = l.price, oldPrice = l.oldPrice, badge = badge, bullets = l.featureList.take(4), business = s.businessName, phone = s.phone,
        footer = listOf(s.city, s.deliveryText).filter { it.isNotBlank() }.joinToString(" • ")
    )

    LaunchedEffect(l, format, template, badge, product, mode) {
        if (l == null || mode != "poster") return@LaunchedEffect
        delay(200)
        preview = withContext(Dispatchers.Default) { app.posters.render(spec(l, format), product, 0.4f) }
    }

    Page("Studio", l?.title, onBack = { nav.popBackStack() }) { pad ->
        if (l == null) return@Page
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChipRow(listOf("poster" to "🖼 Poster", "video" to "🎬 Video ad"), mode) { mode = it }
            // template
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PosterTemplates.all.forEach { t ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { template = t.id }) {
                        Box(Modifier.size(50.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(t.bg1), Color(t.bg2))))
                            .border(if (template == t.id) 3.dp else 1.dp, if (template == t.id) Gold else Line, CircleShape), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(16.dp).clip(CircleShape).background(Color(t.accent)))
                        }
                        Text(t.name, color = if (template == t.id) Gold2 else Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
            // photo
            Row(Modifier.horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                l.imageList.forEach { ref ->
                    Box(Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                        .border(if (ref == imageRef) 3.dp else 0.dp, Gold, RoundedCornerShape(12.dp)).clickable { imageRef = ref }) {
                        AsyncImage(ref, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(3.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AI background remove", color = Ink, style = MaterialTheme.typography.bodyMedium)
                    Text("Product kaat kar premium background par", color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                if (imgBusy) CircularProgressIndicator(Modifier.size(20.dp), color = Gold, strokeWidth = 2.dp)
                Switch(cutout, { cutout = it }, colors = SwitchDefaults.colors(checkedTrackColor = Gold))
            }
            Field(badge, { badge = it }, "Badge (Mega Sale, New, Limited stock…)")

            if (mode == "poster") {
                ChipRow(PosterFormat.all.map { it to PosterFormat.label(it) }, format) { format = it }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val (fw, fh) = PosterFormat.size(format)
                    Box(Modifier.fillMaxWidth(if (format == PosterFormat.STATUS) 0.62f else 0.92f).aspectRatio(fw.toFloat() / fh).clip(RoundedCornerShape(18.dp)).background(Card)) {
                        preview?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                }
                busy?.let { Text(it, color = Gold2, style = MaterialTheme.typography.labelSmall); LinearProgressIndicator(Modifier.fillMaxWidth(), color = Gold, trackColor = Line) }
                fun render(formats: List<String>, then: (List<File>) -> Unit) {
                    if (busy != null) return
                    busy = "Poster ban raha hai…"
                    scope.launch {
                        val files = withContext(Dispatchers.Default) {
                            formats.map { f ->
                                val bmp = app.posters.render(spec(l, f), product, 1f)
                                val file = app.images.saveJpeg(bmp, "${l.code}_${f.lowercase()}_${System.currentTimeMillis()}"); bmp.recycle()
                                withContext(Dispatchers.IO) { runCatching { app.images.toGallery(file, "Marketplace360/${l.code}") } }
                                file
                            }
                        }
                        app.repo.saveListing(l.copy(posterFile = files.first().absolutePath))
                        app.settings.update { it.copy(posterTemplate = template) }
                        busy = null
                        then(files)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GoldButton("WhatsApp", Modifier.weight(1f), Icons.Outlined.Bolt) { render(listOf(format)) { Share.files(app, ctx, it, "image/jpeg", Share.wa(ctx), CopyWriter.caption(l, s)) } }
                    GhostButton("Save", Modifier.weight(1f), Icons.Outlined.Download) { render(listOf(format)) { ctx.toast("Gallery: Pictures/Marketplace360/${l.code}") } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Facebook", Modifier.weight(1f)) { render(listOf(format)) { Share.files(app, ctx, it, "image/jpeg", Share.FB, CopyWriter.caption(l, s)) } }
                    GhostButton("Canva edit", Modifier.weight(1f)) {
                        render(listOf(format)) {
                            if (Share.installed(ctx, Share.CANVA)) Share.files(app, ctx, it, "image/jpeg", Share.CANVA, null)
                            else ctx.openUrl("https://play.google.com/store/apps/details?id=${Share.CANVA}")
                        }
                    }
                }
                GhostButton("Teeno sizes ek saath (Status + Marketplace + Post)", Modifier.fillMaxWidth()) { render(PosterFormat.all) { Share.files(app, ctx, it, "image/jpeg", null, CopyWriter.caption(l, s)) } }
            } else {
                // ---- video ----
                Glass {
                    Text("9 second vertical video ad", color = Ink, style = MaterialTheme.typography.titleSmall)
                    Text("Product zoom → title + features → price pop → WhatsApp CTA. Phone par hi banti hai (internet nahi chahiye).", color = Muted, style = MaterialTheme.typography.labelSmall)
                    Gap(10.dp)
                    if (busy != null) {
                        Text(busy.orEmpty(), color = Gold2, style = MaterialTheme.typography.labelSmall)
                        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth(), color = Gold, trackColor = Line)
                    } else GoldButton(if (videoPath == null) "Video banao" else "Dobara banao", Modifier.fillMaxWidth(), Icons.Outlined.Movie) {
                        busy = "Video ban rahi hai…"; progress = 0f
                        scope.launch {
                            val vs = VideoSpec(template, l.title, listOf(l.brand, l.model).filter { it.isNotBlank() }.joinToString(" • "), l.price, l.oldPrice, badge,
                                l.featureList, s.businessName, s.phone, listOf(s.city, s.deliveryText).filter { it.isNotBlank() }.joinToString(" • "))
                            val out = File(app.images.outDir, "${l.code}_ad_${System.currentTimeMillis()}.mp4")
                            val r = withContext(Dispatchers.Default) { runCatching { app.video.make(vs, product, out) { p -> progress = p } } }
                            r.onSuccess { f ->
                                withContext(Dispatchers.IO) { runCatching { app.video.toGallery(f) } }
                                app.repo.saveListing(l.copy(videoFile = f.absolutePath))
                                videoPath = f.absolutePath
                                ctx.toast("Video tayyar — Movies/Marketplace360")
                            }.onFailure { ctx.toast("Video nahi bani: ${it.message?.take(80)}") }
                            busy = null
                        }
                    }
                }
                videoPath?.let { path ->
                    if (File(path).exists()) {
                        Box(Modifier.fillMaxWidth(0.62f).aspectRatio(9f / 16f).clip(RoundedCornerShape(18.dp)).background(Color.Black).align(Alignment.CenterHorizontally)) {
                            AndroidView(factory = { c -> VideoView(c).apply {
                                setVideoURI(Uri.fromFile(File(path))); setMediaController(MediaController(c)); setOnPreparedListener { mp -> mp.isLooping = true; start() }
                            } }, update = { v -> v.setVideoURI(Uri.fromFile(File(path))); v.start() }, modifier = Modifier.fillMaxSize())
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GoldButton("WhatsApp Status", Modifier.weight(1f), Icons.Outlined.Bolt) {
                                Share.files(app, ctx, listOf(File(path)), "video/mp4", Share.wa(ctx), CopyWriter.caption(l, s)); scope.launch { app.repo.markPosted(l.id, true) }
                            }
                            GhostButton("Facebook", Modifier.weight(1f)) { Share.files(app, ctx, listOf(File(path)), "video/mp4", Share.FB, CopyWriter.caption(l, s)) }
                        }
                    }
                }
            }
        }
    }
}
