package com.tayyab.marketplace.media

import android.content.ContentValues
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
import android.media.Image
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.res.ResourcesCompat
import com.tayyab.marketplace.R
import com.tayyab.marketplace.core.Money
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** What goes into a 9-second vertical video ad (WhatsApp / FB / Insta status). */
data class VideoSpec(
    val template: String,
    val title: String,
    val subtitle: String,
    val price: Long?,
    val oldPrice: Long?,
    val badge: String,
    val features: List<String>,
    val business: String,
    val phone: String,
    val footer: String
)

/**
 * Renders an animated product ad frame by frame on a Canvas and encodes it to H.264 MP4 with
 * MediaCodec (no internet, no external library). Sized for low-RAM phones: 576×1024, 24 fps.
 */
class VideoMaker(private val context: Context) {
    private val bold: Typeface = ResourcesCompat.getFont(context, R.font.poppins_bold) ?: Typeface.DEFAULT_BOLD
    private val medium: Typeface = ResourcesCompat.getFont(context, R.font.poppins_medium) ?: Typeface.DEFAULT

    companion object {
        const val W = 576
        const val H = 1024
        const val FPS = 24
        const val SECONDS = 9f
    }

    // ------------------------------------------------------------------ frames

    private fun ease(x: Float) = (1 - (1 - x.coerceIn(0f, 1f)).let { it * it * it })
    private fun win(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun alpha(c: Int, a: Float) = Color.argb((Color.alpha(c) * a.coerceIn(0f, 1f)).toInt(), Color.red(c), Color.green(c), Color.blue(c))
    private fun p(tf: Typeface, size: Float, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = size; this.color = color }
    private fun fit(pt: Paint, s: String, maxW: Float) { var g = 0; while (pt.measureText(s) > maxW && pt.textSize > 10f && g++ < 60) pt.textSize *= 0.95f }

    /** Draws the frame at time [t] seconds. */
    fun drawFrame(c: Canvas, t: Float, spec: VideoSpec, product: Bitmap?) {
        val tp = PosterTemplates.byId(spec.template)
        val w = W.toFloat(); val h = H.toFloat(); val m = w * 0.07f
        // background with slow drift
        val drift = sin(t / SECONDS * PI).toFloat() * w * 0.15f
        c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(drift, 0f, w - drift, h, tp.bg1, tp.bg2, Shader.TileMode.CLAMP) })
        val deco = Paint(Paint.ANTI_ALIAS_FLAG)
        deco.color = alpha(tp.accent, 0.16f); c.drawCircle(w * 0.9f, h * 0.1f + drift, w * 0.42f, deco)
        deco.color = alpha(Color.WHITE, 0.06f); c.drawCircle(w * 0.05f, h * 0.68f - drift, w * 0.32f, deco)

        // header
        val a0 = ease(win(t, 0f, 0.6f))
        val biz = p(bold, w * 0.05f, alpha(tp.text, a0)); fit(biz, spec.business, w * 0.6f)
        c.drawText(spec.business, m, m + w * 0.06f, biz)
        if (spec.badge.isNotBlank()) {
            val k = ease(win(t, 0.6f, 1.2f))
            val bp = p(bold, w * 0.04f, tp.onAccent); val label = spec.badge.uppercase(); fit(bp, label, w * 0.4f)
            val bw = bp.measureText(label) + w * 0.07f
            val x = w - m - bw + (1 - k) * (bw + m)
            val r = RectF(x, m, x + bw, m + w * 0.085f)
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tp.accent })
            c.drawText(label, r.left + w * 0.035f, r.centerY() + bp.textSize * 0.36f, bp)
        }

        // product: zoom in (0-3s), move up (3-4s)
        val up = ease(win(t, 3f, 4f))
        val boxH = h * (0.5f - 0.12f * up)
        val boxTop = h * (0.14f - 0.03f * up)
        val box = RectF(m, boxTop, w - m, boxTop + boxH)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(box.centerX(), box.centerY(), box.width() * 0.62f, alpha(tp.accent, 0.45f), alpha(tp.accent, 0f), Shader.TileMode.CLAMP)
        }
        c.drawCircle(box.centerX(), box.centerY(), box.width() * 0.62f, glow)
        if (product != null) {
            val zoom = 0.82f + 0.18f * ease(win(t, 0f, 2.6f)) + 0.02f * sin(t * 2.2f)
            val pa = ease(win(t, 0f, 0.7f))
            val s = min(box.width() / product.width, box.height() / product.height) * zoom
            val pw = product.width * s; val ph = product.height * s
            val dst = RectF(box.centerX() - pw / 2, box.bottom - ph, box.centerX() + pw / 2, box.bottom)
            val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(Color.BLACK, 0.35f * pa); maskFilter = BlurMaskFilter(w * 0.03f, BlurMaskFilter.Blur.NORMAL) }
            c.drawOval(RectF(dst.left + pw * 0.15f, dst.bottom - w * 0.015f, dst.right - pw * 0.15f, dst.bottom + w * 0.03f), sh)
            c.drawBitmap(product, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = (255 * pa).toInt() })
        }

        // title + subtitle (3s+)
        var y = box.bottom + w * 0.08f
        val ta = ease(win(t, 3.1f, 3.8f))
        val titleP = p(bold, w * 0.065f, alpha(tp.text, ta))
        val lines = PosterRenderer.wrap(spec.title, titleP, w - 2 * m, 2)
        lines.forEach { line -> y += titleP.textSize; c.drawText(line, m + (1 - ta) * w * 0.1f, y, titleP); y += titleP.textSize * 0.2f }
        if (spec.subtitle.isNotBlank()) {
            val sp = p(medium, w * 0.038f, alpha(tp.subText, ta)); fit(sp, spec.subtitle, w - 2 * m)
            y += sp.textSize * 1.3f; c.drawText(spec.subtitle, m, y, sp)
        }
        // features one by one
        y += w * 0.03f
        spec.features.take(3).forEachIndexed { i, f ->
            val fa = ease(win(t, 3.8f + i * 0.5f, 4.3f + i * 0.5f))
            if (fa > 0f) {
                val fp = p(medium, w * 0.04f, alpha(tp.text, fa)); val txt = "✓  $f"; fit(fp, txt, w - 2 * m)
                y += fp.textSize * 1.45f
                c.drawText(txt, m + (1 - fa) * w * 0.2f, y, fp)
            } else y += w * 0.058f
        }

        // price pop (6s+)
        val pk = win(t, 5.8f, 6.4f)
        if (pk > 0f && spec.price != null) {
            val pop = 1f + 0.18f * sin(pk * PI.toFloat()) // overshoot
            val priceStr = Money.format(spec.price)
            val pp = p(bold, w * 0.1f * pop, tp.onAccent); fit(pp, priceStr, w - 2 * m - w * 0.1f)
            val pw = pp.measureText(priceStr) + w * 0.1f
            val ph = w * 0.15f * pop
            val py = h * 0.8f - ph
            val r = RectF(w / 2 - pw / 2, py, w / 2 + pw / 2, py + ph)
            c.drawRoundRect(r, w * 0.04f, w * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(tp.accent, pk * 2f) })
            c.drawText(priceStr, r.centerX() - pp.measureText(priceStr) / 2, r.centerY() + pp.textSize * 0.36f, pp)
            val old = spec.oldPrice
            if (old != null && old > spec.price) {
                val op = p(medium, w * 0.045f, alpha(tp.subText, pk)).apply { isStrikeThruText = true }
                val os = Money.format(old)
                c.drawText(os, w / 2 - op.measureText(os) / 2, r.top - w * 0.03f, op)
            }
        }

        // CTA bar (6.6s+), gentle pulse
        val ca = ease(win(t, 6.6f, 7.2f))
        if (ca > 0f) {
            val barH = h * 0.12f
            val top = h - barH * ca
            c.drawRect(0f, top, w, h, Paint().apply { color = tp.footer })
            val pulse = 1f + 0.04f * sin((t - 6.6f) * 6f)
            val cta = if (spec.phone.isNotBlank()) "WhatsApp: ${spec.phone}" else "Order ke liye message karein"
            val cp = p(bold, w * 0.055f * pulse, tp.onFooter); fit(cp, cta, w - 2 * m)
            c.drawText(cta, w / 2 - cp.measureText(cta) / 2, top + barH * 0.45f, cp)
            val fp = p(medium, w * 0.034f, alpha(tp.onFooter, 0.85f)); fit(fp, spec.footer, w - 2 * m)
            c.drawText(spec.footer, w / 2 - fp.measureText(spec.footer) / 2, top + barH * 0.78f, fp)
        }
    }

    // ------------------------------------------------------------------ encoding

    /** Encodes the ad to [out]. [seconds] can be shortened for previews/tests. Blocking — call off the main thread. */
    fun make(spec: VideoSpec, product: Bitmap?, out: File, seconds: Float = SECONDS, progress: (Float) -> Unit = {}): File {
        val frames = (seconds * FPS).toInt().coerceAtLeast(1)
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, W, H).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        out.parentFile?.mkdirs()
        if (out.exists()) out.delete()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val argb = IntArray(W * H)
        val info = MediaCodec.BufferInfo()
        var track = -1
        var muxing = false
        var frame = 0
        var inputDone = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            var outputDone = false
            var guard = 0
            while (!outputDone && guard++ < frames * 400) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val pts = frame * 1_000_000L / FPS
                        if (frame >= frames) {
                            codec.queueInputBuffer(inIdx, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            drawFrame(canvas, frame.toFloat() / FPS, spec, product)
                            bmp.getPixels(argb, 0, W, 0, 0, W, H)
                            val img = codec.getInputImage(inIdx)
                            if (img != null) writeImage(img, argb) else writeNv12(codec.getInputBuffer(inIdx)!!, argb)
                            codec.queueInputBuffer(inIdx, 0, W * H * 3 / 2, pts, 0)
                            frame++
                            progress(frame.toFloat() / frames)
                        }
                    }
                }
                var drain = true
                while (drain) {
                    val outIdx = codec.dequeueOutputBuffer(info, if (inputDone) 10_000 else 0)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> drain = false
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            track = muxer.addTrack(codec.outputFormat); muxer.start(); muxing = true
                        }
                        outIdx >= 0 -> {
                            val buf = codec.getOutputBuffer(outIdx)
                            if (buf != null && info.size > 0 && muxing && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                                buf.position(info.offset); buf.limit(info.offset + info.size)
                                muxer.writeSampleData(track, buf, info)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) { outputDone = true; drain = false }
                        }
                        else -> drain = false
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { if (muxing) muxer.stop() }
            runCatching { muxer.release() }
            bmp.recycle()
        }
        if (!out.exists() || out.length() < 1000) throw IllegalStateException("Video encode nahi hui (phone ka encoder masla).")
        return out
    }

    private fun yuv(px: Int): Triple<Int, Int, Int> {
        val r = (px shr 16) and 0xff; val g = (px shr 8) and 0xff; val b = px and 0xff
        return Triple(
            (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255),
            (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255),
            (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)
        )
    }

    private fun writeImage(img: Image, argb: IntArray) {
        val planes = img.planes
        val yP = planes[0]; val uP = planes[1]; val vP = planes[2]
        val yBuf = yP.buffer; val uBuf = uP.buffer; val vBuf = vP.buffer
        val yRow = ByteArray(W)
        for (y in 0 until H) {
            val base = y * W
            for (x in 0 until W) {
                val px = argb[base + x]
                val r = (px shr 16) and 0xff; val g = (px shr 8) and 0xff; val b = px and 0xff
                yRow[x] = ((((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255)).toByte()
            }
            val off = y * yP.rowStride
            if (yP.pixelStride == 1) { yBuf.position(off); yBuf.put(yRow, 0, W) }
            else for (x in 0 until W) yBuf.put(off + x * yP.pixelStride, yRow[x])
        }
        for (y in 0 until H / 2) {
            val uRow = y * uP.rowStride; val vRow = y * vP.rowStride
            val src = (y * 2) * W
            for (x in 0 until W / 2) {
                val px = argb[src + x * 2]
                val r = (px shr 16) and 0xff; val g = (px shr 8) and 0xff; val b = px and 0xff
                uBuf.put(uRow + x * uP.pixelStride, ((((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255)).toByte())
                vBuf.put(vRow + x * vP.pixelStride, ((((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255)).toByte())
            }
        }
    }

    /** Fallback for encoders without Image access: NV12 (semi-planar). */
    private fun writeNv12(buf: ByteBuffer, argb: IntArray) {
        buf.clear()
        for (i in 0 until W * H) buf.put(yuv(argb[i]).first.toByte())
        for (y in 0 until H / 2) for (x in 0 until W / 2) {
            val (_, u, v) = yuv(argb[(y * 2) * W + x * 2])
            buf.put(u.toByte()); buf.put(v.toByte())
        }
    }

    /** Copies the MP4 into Movies/Marketplace360 so WhatsApp / Facebook can pick it. */
    fun toGallery(file: File): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Marketplace360")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val r = context.contentResolver
        val uri = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        r.openOutputStream(uri)?.use { o -> file.inputStream().use { it.copyTo(o) } }
        values.clear(); values.put(MediaStore.Video.Media.IS_PENDING, 0)
        r.update(uri, values, null, null)
        return uri
    }
}
