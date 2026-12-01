package com.tayyab.marketplace.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.tayyab.marketplace.R
import com.tayyab.marketplace.core.Money

object PosterFormat {
    const val STATUS = "STATUS"        // WhatsApp / FB / Insta status 9:16
    const val SQUARE = "SQUARE"        // Facebook Marketplace 1:1
    const val PORTRAIT = "PORTRAIT"    // Instagram / FB feed 4:5
    const val FB_AD = "FB_AD"          // Facebook / Meta ad 1.91:1
    const val SHOPIFY = "SHOPIFY"      // clean square product photo 2048
    const val ETSY = "ETSY"            // clean 4:3 product photo
    val all = listOf(STATUS, SQUARE, PORTRAIT, FB_AD, SHOPIFY, ETSY)
    fun label(f: String) = when (f) {
        STATUS -> "WhatsApp Status"; SQUARE -> "FB Marketplace"; PORTRAIT -> "Instagram post"; FB_AD -> "Facebook ad"; SHOPIFY -> "Shopify"; else -> "Etsy"
    }
    fun ratio(f: String) = when (f) { STATUS -> "9:16"; SQUARE -> "1:1"; PORTRAIT -> "4:5"; FB_AD -> "1.91:1"; SHOPIFY -> "1:1 clean"; else -> "4:3 clean" }
    fun size(f: String): Pair<Int, Int> = when (f) {
        STATUS -> 1080 to 1920; SQUARE -> 1080 to 1080; PORTRAIT -> 1080 to 1350; FB_AD -> 1200 to 628; SHOPIFY -> 2048 to 2048; else -> 2000 to 1500
    }
    fun clean(f: String) = f == SHOPIFY || f == ETSY
}

/** A poster colour/style preset. */
data class PosterTemplate(
    val id: String,
    val name: String,
    val bg1: Int,
    val bg2: Int,
    val accent: Int,
    val onAccent: Int,
    val text: Int,
    val subText: Int,
    val footer: Int,
    val onFooter: Int,
    /** 0 = spotlight, 1 = diagonal band, 2 = white card */
    val style: Int
)

object PosterTemplates {
    private fun c(hex: String) = Color.parseColor(hex)
    val all = listOf(
        PosterTemplate("blue_gold", "Royal Blue Gold", c("#0B2A6F"), c("#1D4ED8"), c("#E3B341"), c("#111111"), Color.WHITE, c("#DBEAFE"), c("#E3B341"), c("#111111"), 2),
        PosterTemplate("white_blue", "Clean White Blue", c("#FFFFFF"), c("#EAF1FF"), c("#1D4ED8"), Color.WHITE, c("#0B1A3A"), c("#475569"), c("#1D4ED8"), Color.WHITE, 2),
        PosterTemplate("midnight_gold", "Midnight Gold", c("#0B1020"), c("#1C2541"), c("#F5C542"), c("#111111"), Color.WHITE, c("#B8C1D9"), c("#F5C542"), c("#111111"), 0),
        PosterTemplate("red_sale", "Red Mega Sale", c("#DC2626"), c("#7F1D1D"), c("#FDE047"), c("#111111"), Color.WHITE, c("#FEE2E2"), c("#111111"), Color.WHITE, 1),
        PosterTemplate("clean_white", "Clean White", c("#FFFFFF"), c("#E8EEF7"), c("#2563EB"), Color.WHITE, c("#0F172A"), c("#475569"), c("#0F172A"), Color.WHITE, 2),
        PosterTemplate("neon_purple", "Neon Purple", c("#1E0B3A"), c("#4C1D95"), c("#22D3EE"), c("#0B1020"), Color.WHITE, c("#DDD6FE"), c("#22D3EE"), c("#0B1020"), 0),
        PosterTemplate("emerald", "Emerald Pro", c("#064E3B"), c("#047857"), c("#FBBF24"), c("#111111"), Color.WHITE, c("#D1FAE5"), c("#FBBF24"), c("#111111"), 1),
        PosterTemplate("sunset", "Sunset Coral", c("#F97316"), c("#DB2777"), Color.WHITE, c("#B91C1C"), Color.WHITE, c("#FFEDD5"), c("#111111"), Color.WHITE, 0),
        PosterTemplate("royal_blue", "Royal Blue", c("#0A2A66"), c("#1D4ED8"), c("#FACC15"), c("#111111"), Color.WHITE, c("#DBEAFE"), c("#FACC15"), c("#111111"), 2),
        PosterTemplate("black_friday", "Black Friday", c("#000000"), c("#1F1F23"), c("#EF4444"), Color.WHITE, Color.WHITE, c("#A1A1AA"), c("#EF4444"), Color.WHITE, 1)
    )
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.first()
}

data class PosterSpec(
    val format: String = PosterFormat.STATUS,
    val template: String = "midnight_gold",
    val title: String = "",
    val subtitle: String = "",
    val price: Long? = null,
    val oldPrice: Long? = null,
    val badge: String = "",
    val bullets: List<String> = emptyList(),
    val business: String = "",
    val phone: String = "",
    val footer: String = "",
    val cta: String = "Order ke liye WhatsApp karein"
)

/** Draws WhatsApp-status / Marketplace / feed posters on a Canvas (no network, works offline). */
class PosterRenderer(context: Context) {
    private val bold: Typeface = ResourcesCompat.getFont(context, R.font.poppins_bold) ?: Typeface.DEFAULT_BOLD
    private val medium: Typeface = ResourcesCompat.getFont(context, R.font.poppins_medium) ?: Typeface.DEFAULT
    private val regular: Typeface = ResourcesCompat.getFont(context, R.font.poppins_regular) ?: Typeface.DEFAULT

    /** [scale] < 1 renders a smaller preview with identical layout. */
    fun render(spec: PosterSpec, product: Bitmap?, scale: Float = 1f): Bitmap {
        val (fw, fh) = PosterFormat.size(spec.format)
        val w = (fw * scale).toInt().coerceAtLeast(200)
        val h = (fh * scale).toInt().coerceAtLeast(200)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val t = PosterTemplates.byId(spec.template)
        val W = w.toFloat(); val H = h.toFloat()
        val m = W * 0.06f
        if (PosterFormat.clean(spec.format)) { drawClean(c, W, H, product); return bmp }
        if (spec.format == PosterFormat.FB_AD) { drawLandscape(c, W, H, spec, t, product); return bmp }
        val tall = spec.format == PosterFormat.STATUS || spec.format == PosterFormat.PORTRAIT
        val status = spec.format == PosterFormat.STATUS

        // ---- background ----
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, W, H, t.bg1, t.bg2, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, W, H, bg)
        val deco = Paint(Paint.ANTI_ALIAS_FLAG)
        when (t.style) {
            1 -> {
                deco.color = withAlpha(t.accent, 46)
                val path = android.graphics.Path().apply { moveTo(0f, H * 0.62f); lineTo(W, H * 0.40f); lineTo(W, H * 0.55f); lineTo(0f, H * 0.77f); close() }
                c.drawPath(path, deco)
                deco.color = withAlpha(Color.WHITE, 18)
                c.drawCircle(W * 0.1f, H * 0.12f, W * 0.28f, deco)
            }
            2 -> {
                deco.color = withAlpha(t.accent, 26)
                c.drawCircle(W * 0.95f, H * 0.05f, W * 0.45f, deco)
                c.drawCircle(W * 0.02f, H * 0.7f, W * 0.22f, deco)
            }
            else -> {
                deco.color = withAlpha(t.accent, 34)
                c.drawCircle(W * 0.92f, H * 0.08f, W * 0.38f, deco)
                deco.color = withAlpha(Color.WHITE, 14)
                c.drawCircle(W * 0.05f, H * 0.62f, W * 0.3f, deco)
            }
        }

        // ---- header: business name + badge ----
        var y = m * 0.9f
        val headerH = W * 0.09f
        val biz = paint(bold, W * 0.042f, t.text)
        fit(biz, spec.business, W * 0.55f)
        c.drawText(spec.business, m, y + headerH * 0.62f, biz)
        if (spec.badge.isNotBlank()) {
            val bp = paint(bold, W * 0.036f, t.onAccent)
            val label = spec.badge.uppercase()
            fit(bp, label, W * 0.36f)
            val bw = bp.measureText(label) + W * 0.06f
            val r = RectF(W - m - bw, y + headerH * 0.08f, W - m, y + headerH * 0.92f)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill(t.accent))
            c.drawText(label, r.centerX() - bp.measureText(label) / 2, r.centerY() + bp.textSize * 0.36f, bp)
        }
        y += headerH + m * 0.4f

        // ---- measure text blocks bottom-up ----
        val footerH = if (status) W * 0.2f else W * 0.13f
        val titleP = paint(bold, W * (if (tall) 0.064f else 0.058f), t.text)
        val maxTitleLines = if (status) 3 else 2
        var titleLines = wrap(spec.title.ifBlank { "Product" }, titleP, W - 2 * m, maxTitleLines)
        while (titleLines.size == maxTitleLines && titleP.textSize > W * 0.045f && titleLines.last().endsWith("…")) {
            titleP.textSize *= 0.92f
            titleLines = wrap(spec.title, titleP, W - 2 * m, maxTitleLines)
        }
        val titleH = titleLines.size * titleP.textSize * 1.18f
        val subP = paint(medium, W * 0.034f, t.subText)
        val subH = if (spec.subtitle.isNotBlank()) subP.textSize * 1.5f else 0f
        val hasOld = spec.oldPrice != null && spec.price != null && spec.oldPrice > spec.price
        val priceH = W * 0.15f + if (hasOld) W * 0.06f else 0f
        val bulletP = paint(regular, W * 0.036f, t.text)
        var bullets = if (tall) spec.bullets.filter { it.isNotBlank() }.take(if (status) 4 else 3) else emptyList()
        fun bulletsH() = bullets.size * bulletP.textSize * 1.55f
        fun productH() = H - y - footerH - titleH - subH - priceH - bulletsH() - m * 2.2f
        while (bullets.isNotEmpty() && productH() < H * (if (status) 0.30f else 0.32f)) bullets = bullets.dropLast(1)
        val pH = productH().coerceAtLeast(H * 0.2f)

        // ---- product image ----
        val box = RectF(m, y, W - m, y + pH)
        if (t.style == 2) {
            val card = RectF(box.left, box.top, box.right, box.bottom)
            val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, 40); maskFilter = BlurMaskFilter(W * 0.025f, BlurMaskFilter.Blur.NORMAL) }
            c.drawRoundRect(RectF(card.left + W * 0.01f, card.top + W * 0.015f, card.right + W * 0.01f, card.bottom + W * 0.015f), W * 0.05f, W * 0.05f, sh)
            c.drawRoundRect(card, W * 0.05f, W * 0.05f, fill(Color.WHITE))
        } else {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(box.centerX(), box.centerY(), maxOf(box.width(), box.height()) * 0.6f,
                    withAlpha(t.accent, 90), withAlpha(t.accent, 0), Shader.TileMode.CLAMP)
            }
            c.drawCircle(box.centerX(), box.centerY(), maxOf(box.width(), box.height()) * 0.6f, glow)
        }
        if (product != null) {
            val inner = RectF(box.left + box.width() * 0.06f, box.top + box.height() * 0.06f, box.right - box.width() * 0.06f, box.bottom - box.height() * 0.08f)
            val dst = fitRect(product.width, product.height, inner)
            // soft floor shadow
            val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(Color.BLACK, if (t.style == 2) 35 else 70); maskFilter = BlurMaskFilter(W * 0.03f, BlurMaskFilter.Blur.NORMAL) }
            c.drawOval(RectF(dst.left + dst.width() * 0.12f, dst.bottom - W * 0.02f, dst.right - dst.width() * 0.12f, dst.bottom + W * 0.03f), shadow)
            c.drawBitmap(product, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val ph = paint(medium, W * 0.04f, if (t.style == 2) Color.GRAY else t.subText)
            val s = "Product photo"
            c.drawText(s, box.centerX() - ph.measureText(s) / 2, box.centerY(), ph)
        }
        y = box.bottom + m * 0.6f

        // ---- title / subtitle ----
        for (line in titleLines) {
            y += titleP.textSize
            c.drawText(line, m, y, titleP)
            y += titleP.textSize * 0.18f
        }
        if (subH > 0) {
            fit(subP, spec.subtitle, W - 2 * m)
            y += subP.textSize * 1.25f
            c.drawText(spec.subtitle, m, y, subP)
        }
        y += m * 0.4f

        // ---- price ----
        if (hasOld) {
            val op = paint(medium, W * 0.042f, t.subText).apply { isStrikeThruText = true }
            val os = Money.format(spec.oldPrice)
            y += W * 0.05f
            c.drawText(os, m, y, op)
            val off = (((spec.oldPrice!! - spec.price!!) * 100) / spec.oldPrice).toInt()
            if (off > 0) {
                val dp = paint(bold, W * 0.034f, t.onAccent)
                val ds = "-$off% OFF"
                val x = m + op.measureText(os) + W * 0.03f
                val r = RectF(x, y - W * 0.045f, x + dp.measureText(ds) + W * 0.04f, y + W * 0.012f)
                c.drawRoundRect(r, W * 0.02f, W * 0.02f, fill(t.accent))
                c.drawText(ds, r.left + W * 0.02f, r.centerY() + dp.textSize * 0.36f, dp)
            }
            y += W * 0.01f
        }
        val priceStr = if (spec.price != null) Money.format(spec.price) else "Price on call"
        val pp = paint(bold, W * 0.095f, t.onAccent)
        fit(pp, priceStr, W - 2 * m - W * 0.08f)
        val pr = RectF(m, y + W * 0.012f, m + pp.measureText(priceStr) + W * 0.08f, y + W * 0.012f + W * 0.13f)
        c.drawRoundRect(pr, W * 0.035f, W * 0.035f, fill(t.accent))
        c.drawText(priceStr, pr.left + W * 0.04f, pr.centerY() + pp.textSize * 0.36f, pp)
        y = pr.bottom + m * 0.45f

        // ---- bullets ----
        for (b in bullets) {
            y += bulletP.textSize * 1.3f
            val tick = paint(bold, bulletP.textSize, t.accent)
            c.drawText("✓", m, y, tick)
            val text = b.trim()
            val bp = Paint(bulletP); fit(bp, text, W - 2 * m - W * 0.06f)
            c.drawText(text, m + W * 0.06f, y, bp)
            y += bulletP.textSize * 0.25f
        }

        // ---- footer ----
        val fr = RectF(0f, H - footerH, W, H)
        c.drawRect(fr, fill(t.footer))
        val fp = paint(bold, W * 0.045f, t.onFooter)
        val sp = paint(medium, W * 0.03f, withAlpha(t.onFooter, 220))
        if (status) {
            val cta = spec.cta
            fit(fp, cta, W - 2 * m)
            c.drawText(cta, W / 2 - fp.measureText(cta) / 2, fr.top + footerH * 0.36f, fp)
            val ph = if (spec.phone.isNotBlank()) "WhatsApp: ${spec.phone}" else ""
            val p2 = paint(bold, W * 0.05f, t.onFooter)
            fit(p2, ph, W - 2 * m)
            c.drawText(ph, W / 2 - p2.measureText(ph) / 2, fr.top + footerH * 0.64f, p2)
            fit(sp, spec.footer, W - 2 * m)
            c.drawText(spec.footer, W / 2 - sp.measureText(spec.footer) / 2, fr.top + footerH * 0.87f, sp)
        } else {
            val ph = if (spec.phone.isNotBlank()) "WhatsApp ${spec.phone}" else spec.cta
            fit(fp, ph, W - 2 * m)
            c.drawText(ph, m, fr.top + footerH * 0.46f, fp)
            fit(sp, spec.footer, W - 2 * m)
            c.drawText(spec.footer, m, fr.top + footerH * 0.8f, sp)
        }
        return bmp
    }

    /** Shopify / Etsy: clean studio photo — light background, soft shadow, no text (platform rules). */
    private fun drawClean(c: Canvas, W: Float, H: Float, product: Bitmap?) {
        c.drawRect(0f, 0f, W, H, Paint().apply { shader = RadialGradient(W / 2, H * 0.45f, maxOf(W, H) * 0.75f, Color.WHITE, Color.parseColor("#EEF1F6"), Shader.TileMode.CLAMP) })
        if (product == null) return
        val box = RectF(W * 0.1f, H * 0.08f, W * 0.9f, H * 0.86f)
        val dst = fitRect(product.width, product.height, box)
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 0, 0, 0); maskFilter = BlurMaskFilter(W * 0.025f, BlurMaskFilter.Blur.NORMAL) }
        c.drawOval(RectF(dst.left + dst.width() * 0.1f, dst.bottom - H * 0.015f, dst.right - dst.width() * 0.1f, dst.bottom + H * 0.03f), sh)
        c.drawBitmap(product, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    }

    /** Facebook / Meta ad 1.91:1 — product left, offer right. */
    private fun drawLandscape(c: Canvas, W: Float, H: Float, spec: PosterSpec, t: PosterTemplate, product: Bitmap?) {
        c.drawRect(0f, 0f, W, H, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, W, H, t.bg1, t.bg2, Shader.TileMode.CLAMP) })
        val m = H * 0.07f
        val left = RectF(m, m, W * 0.47f, H - m)
        c.drawRoundRect(left, H * 0.06f, H * 0.06f, fill(Color.WHITE))
        if (product != null) c.drawBitmap(product, null, fitRect(product.width, product.height, RectF(left.left + m * 0.6f, left.top + m * 0.6f, left.right - m * 0.6f, left.bottom - m * 0.6f)), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val x = W * 0.52f; val maxW = W - x - m
        var y = m + H * 0.05f
        val biz = paint(medium, H * 0.05f, t.subText); fit(biz, spec.business, maxW); c.drawText(spec.business, x, y, biz)
        if (spec.badge.isNotBlank()) {
            val bp = paint(bold, H * 0.045f, t.onAccent); val label = spec.badge.uppercase(); fit(bp, label, maxW * 0.6f)
            val r = RectF(W - m - bp.measureText(label) - H * 0.06f, m, W - m, m + H * 0.085f)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, fill(t.accent)); c.drawText(label, r.left + H * 0.03f, r.centerY() + bp.textSize * 0.36f, bp)
        }
        y += H * 0.06f
        val tp = paint(bold, H * 0.075f, t.text)
        wrap(spec.title.ifBlank { "Product" }, tp, maxW, 3).forEach { y += tp.textSize * 1.1f; c.drawText(it, x, y, tp) }
        val hasOld = spec.oldPrice != null && spec.price != null && spec.oldPrice > spec.price
        if (hasOld) { y += H * 0.08f; val op = paint(medium, H * 0.05f, t.subText).apply { isStrikeThruText = true }; c.drawText(Money.format(spec.oldPrice), x, y, op) }
        val ps = if (spec.price != null) Money.format(spec.price) else "Price on call"
        val pp = paint(bold, H * 0.1f, t.onAccent); fit(pp, ps, maxW - H * 0.08f)
        val pr = RectF(x, y + H * 0.03f, x + pp.measureText(ps) + H * 0.08f, y + H * 0.03f + H * 0.15f)
        c.drawRoundRect(pr, H * 0.04f, H * 0.04f, fill(t.accent)); c.drawText(ps, pr.left + H * 0.04f, pr.centerY() + pp.textSize * 0.36f, pp)
        val cta = if (spec.phone.isNotBlank()) "WhatsApp ${spec.phone}" else spec.cta
        val fp = paint(bold, H * 0.05f, t.text); fit(fp, cta, maxW)
        c.drawText(cta, x, H - m, fp)
    }

    // ---------- helpers ----------

    private fun paint(tf: Typeface, size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = size; this.color = color }
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    private fun withAlpha(color: Int, a: Int) = Color.argb(a.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun fit(p: Paint, s: String, maxW: Float) {
        var guard = 0
        while (s.isNotEmpty() && p.measureText(s) > maxW && p.textSize > 8f && guard++ < 60) p.textSize *= 0.95f
    }

    private fun fitRect(bw: Int, bh: Int, box: RectF): RectF {
        val s = minOf(box.width() / bw, box.height() / bh)
        val w = bw * s; val h = bh * s
        val l = box.centerX() - w / 2; val tp = box.bottom - h // sit on the floor
        return RectF(l, tp, l + w, tp + h)
    }

    companion object {
        /** Word-wraps [text] into at most [maxLines]; the last line gets "…" when cut. */
        fun wrap(text: String, p: Paint, maxW: Float, maxLines: Int): List<String> {
            val words = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val lines = mutableListOf<String>()
            var cur = ""
            var i = 0
            while (i < words.size) {
                val w = words[i]
                val next = if (cur.isEmpty()) w else "$cur $w"
                if (p.measureText(next) <= maxW || cur.isEmpty()) {
                    cur = next; i++
                } else {
                    lines += cur; cur = ""
                    if (lines.size == maxLines) break
                }
            }
            if (cur.isNotEmpty() && lines.size < maxLines) lines += cur
            if (i < words.size && lines.isNotEmpty()) {
                var last = lines.last()
                while (last.isNotEmpty() && p.measureText("$last…") > maxW) last = last.dropLast(1)
                lines[lines.size - 1] = "$last…"
            }
            return lines
        }
    }
}
