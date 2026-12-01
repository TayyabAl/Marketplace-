package com.tayyab.marketplace.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.tayyab.marketplace.MarketApp
import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.ui.theme.*

val LocalApp = staticCompositionLocalOf<MarketApp> { error("no app") }

fun money(p: Long?) = Money.format(p)
fun parseMoney(t: String) = Money.parseToPaisa(t)
fun Context.toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
fun Context.copy(label: String, text: String) {
    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
    toast("$label copy ✓")
}
fun Context.openUrl(url: String) {
    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Link nahi khula") }
}
fun Context.shareText(text: String, pkg: String? = null) {
    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    try {
        if (pkg != null && packageManager.getLaunchIntentForPackage(pkg) != null) startActivity(i.setPackage(pkg))
        else startActivity(Intent.createChooser(i, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) { toast("Share nahi hua") }
}

@Composable fun Gap(h: Dp = 10.dp) = Spacer(Modifier.height(h))
@Composable fun WGap(w: Dp = 10.dp) = Spacer(Modifier.width(w))

/** Page scaffold: gold-accent title bar, optional back. */
@Composable
fun Page(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit
) {
    Scaffold(
        containerColor = Navy,
        contentWindowInsets = if (onBack != null) WindowInsets.navigationBars else WindowInsets(0, 0, 0, 0),
        topBar = { Column {
            Row(
                Modifier.fillMaxWidth().background(Navy).statusBarsPadding().padding(start = if (onBack != null) 4.dp else 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Ink) }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                actions()
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(BrassSoft))
        } },
        floatingActionButton = fab,
        content = content
    )
}

@Composable
fun Glass(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 14.dp, highlight: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(Card)
            .border(if (highlight) 1.5.dp else 1.dp, if (highlight) Brass else Line, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content
    )
}

@Composable
fun Hero(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxWidth().clip(shape).background(HeroBrush).border(1.5.dp, Brass.copy(alpha = 0.8f), shape)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Gold.copy(alpha = 0.07f), size.width * 0.5f, Offset(size.width * 1.0f, 0f))
            drawCircle(Brass.copy(alpha = 0.10f), size.width * 0.3f, Offset(0f, size.height))
            drawLine(Brass.copy(alpha = 0.5f), Offset(size.width * 0.06f, 1.5f), Offset(size.width * 0.5f, 1.5f), 2f)
        }
        Column(Modifier.fillMaxWidth().padding(18.dp), content = content)
    }
}

@Composable
fun GoldButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape).background(if (enabled) GoldBrush else Brush.linearGradient(listOf(Muted.copy(alpha = 0.4f), Muted.copy(alpha = 0.4f)))).border(1.dp, if (enabled) Brass.copy(alpha = 0.7f) else Line, shape)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp)); WGap(8.dp) }
        Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.clip(shape).background(Card).border(1.dp, if (enabled) Gold.copy(alpha = 0.5f) else Line, shape).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) { Icon(icon, null, tint = Gold, modifier = Modifier.size(18.dp)); WGap(6.dp) }
        Text(text, color = if (enabled) Gold else Muted, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Tag(text: String, color: Color = Gold, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun Thumb(ref: String?, size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.size(size).clip(shape).background(Color.White).border(1.dp, Line, shape), contentAlignment = Alignment.Center) {
        if (ref.isNullOrBlank()) Icon(Icons.Outlined.Inventory2, null, tint = Color(0xFFB0B8C6), modifier = Modifier.size(size / 2))
        else AsyncImage(ref, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
    }
}

/** Circular 0..100 score with grade colour. */
@Composable
fun ScoreRing(score: Int, dim: Dp = 54.dp, label: String? = null) {
    val anim by animateFloatAsState(score / 100f, tween(900), label = "score")
    val col = scoreColor(score)
    Box(Modifier.size(dim), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = dim.toPx() * 0.1f
            drawArc(Line, 0f, 360f, false, style = Stroke(st))
            drawArc(col, -90f, 360f * anim, false, style = Stroke(st, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$score", color = Ink, fontWeight = FontWeight.Bold, fontSize = (dim.value * 0.3f).sp)
            if (label != null) Text(label, color = Muted, fontSize = (dim.value * 0.15f).sp)
        }
    }
}

fun scoreColor(score: Int) = when { score >= 75 -> Green; score >= 55 -> Gold; score >= 40 -> Amber; else -> Red }

@Composable
fun Stat(value: String, label: String, modifier: Modifier = Modifier, color: Color = Ink) {
    Column(modifier) {
        Text(value, color = color, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label, color = Muted, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun Section(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(BrassBrush))
        WGap(8.dp)
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = Gold) }
    }
}

@Composable
fun KV(k: String, v: String, color: Color = Ink, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(v, color = color, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, textAlign = TextAlign.End)
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, singleLine: Boolean = true, minLines: Int = 1,
          keyboard: KeyboardType = KeyboardType.Text, hint: String? = null) {
    OutlinedTextField(
        value, onChange, label = { Text(label, maxLines = 1) }, modifier = modifier.fillMaxWidth(), singleLine = singleLine, minLines = minLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard), supportingText = hint?.let { { Text(it) } }, shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Gold, unfocusedBorderColor = Line, focusedLabelColor = Gold,
            focusedContainerColor = Card, unfocusedContainerColor = Card, cursorColor = Gold, focusedTextColor = Ink, unfocusedTextColor = Ink)
    )
}

@Composable
fun MoneyField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String? = null) =
    Field(value, onChange, label, modifier, keyboard = KeyboardType.Decimal, hint = hint)

@Composable
fun Empty(title: String, text: String, icon: ImageVector, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(70.dp).clip(CircleShape).background(Gold.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Gold, modifier = Modifier.size(32.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = Ink, textAlign = TextAlign.Center)
        Text(text, style = MaterialTheme.typography.bodySmall, color = Muted, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

@Composable
fun ChipRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScrollSafe(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (k, l) ->
            val sel = k == selected
            Box(Modifier.clip(RoundedCornerShape(50)).background(if (sel) Gold else Card).border(1.dp, if (sel) Gold else Line, RoundedCornerShape(50))
                .clickable { onSelect(k) }.padding(horizontal = 14.dp, vertical = 7.dp)) {
                Text(l, color = if (sel) Color.White else Ink, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
fun Modifier.horizontalScrollSafe(): Modifier = this.then(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()))

@Composable
fun Bar(progress: Float, modifier: Modifier = Modifier, color: Color = Gold) {
    val anim by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900), label = "bar")
    Box(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(Line)) {
        Box(Modifier.fillMaxWidth(anim).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(if (color == Gold) GoldBrush else Brush.linearGradient(listOf(color, color))))
    }
}
