package com.example.musicplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import coil.imageLoader
import coil.request.ImageRequest
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** One pixel per QR module; draw it scaled up with nearest-neighbour filtering to keep it crisp. */
fun qrBitmap(text: String): Bitmap {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L, EncodeHintType.MARGIN to 2)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    val pixels = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, m.width, m.height, Bitmap.Config.ARGB_8888)
}

private fun font(context: Context, weight: Int): Typeface {
    val base = ResourcesCompat.getFont(context, R.font.outfit) ?: Typeface.DEFAULT
    return if (Build.VERSION.SDK_INT >= 28) Typeface.create(base, weight, false) else Typeface.create(base, if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
}

/** 1080x1920 PNG: artwork-tinted gradient, big cover, title and artist. */
suspend fun renderNowPlayingCard(context: Context, song: Song): ByteArray {
    val request = ImageRequest.Builder(context).data(song.artUri).size(900).allowHardware(false).build()
    val cover = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    return withContext(Dispatchers.Default) {
        val w = 1080
        val h = 1920
        val accent = (cover?.let(::vividColor) ?: androidx.compose.ui.graphics.Color(0xFF8B5CF6)).toArgb()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, w * 0.4f, h.toFloat(), accent, 0xFF0A0A12.toInt(), Shader.TileMode.CLAMP) })

        val size = 860f
        val rect = RectF((w - size) / 2, 360f, (w + size) / 2, 360f + size)
        val radius = 64f
        c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1A1530.toInt()
            setShadowLayer(80f, 0f, 30f, (accent and 0x00FFFFFF) or 0xAA000000.toInt())
        })
        if (cover != null) {
            val shader = android.graphics.BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                val scale = maxOf(size / cover.width, size / cover.height)
                setLocalMatrix(android.graphics.Matrix().apply {
                    setScale(scale, scale)
                    postTranslate(rect.left + (size - cover.width * scale) / 2, rect.top + (size - cover.height * scale) / 2)
                })
            }
            c.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        }

        fun text(s: String, y: Float, px: Float, weight: Int, alpha: Int) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFFFF or (alpha shl 24)
                textSize = px
                typeface = font(context, weight)
                textAlign = Paint.Align.CENTER
            }
            c.drawText(TextUtils.ellipsize(s, p, w - 160f, TextUtils.TruncateAt.END).toString(), w / 2f, y, p)
        }
        text("NOW PLAYING", 280f, 40f, 600, 0xB3)
        text(song.title, 1390f, 84f, 700, 0xFF)
        text(song.artist, 1480f, 52f, 400, 0xCC)
        text(song.album, 1550f, 40f, 400, 0x88)
        text("♪ Iris", 1800f, 38f, 600, 0x99)

        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}

/** 1080x1350 PNG of one lyric line over the blurred cover, with the song underneath. */
suspend fun renderLyricCard(context: Context, song: Song, line: String): ByteArray {
    val request = ImageRequest.Builder(context).data(song.artUri).size(600).allowHardware(false).build()
    val cover = (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap
    return withContext(Dispatchers.Default) {
        val w = 1080
        val h = 1350
        val accent = (cover?.let(::vividColor) ?: androidx.compose.ui.graphics.Color(0xFF8B5CF6)).toArgb()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val full = android.graphics.Rect(0, 0, w, h)
        if (cover != null) {
            // A tiny copy stretched back up with filtering reads as a soft blur, with no RenderScript needed.
            val tiny = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(cover, 48, 48, true), 12, 15, true)
            c.drawBitmap(tiny, null, full, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            c.drawColor(accent)
        }
        c.drawPaint(Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0x66000000, 0xD9000000.toInt(), Shader.TileMode.CLAMP) })

        val quote = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 84f; typeface = font(context, 700) }
        val layout = android.text.StaticLayout.Builder.obtain(line, 0, line.length, quote, w - 200)
            .setLineSpacing(0f, 1.15f).setMaxLines(8).setEllipsize(TextUtils.TruncateAt.END).build()
        c.save()
        c.translate(100f, (h - 260f - layout.height) / 2 + 40f)
        layout.draw(c)
        c.restore()

        // Song footer: small cover, title and artist.
        val art = RectF(100f, h - 260f, 260f, h - 100f)
        if (cover != null) {
            val shader = android.graphics.BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setRectToRect(RectF(0f, 0f, cover.width.toFloat(), cover.height.toFloat()), art, android.graphics.Matrix.ScaleToFit.FILL) })
            }
            c.drawRoundRect(art, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        }
        fun text(s: String, y: Float, px: Float, weight: Int, alpha: Int) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFF or (alpha shl 24); textSize = px; typeface = font(context, weight) }
            c.drawText(TextUtils.ellipsize(s, p, w - 400f, TextUtils.TruncateAt.END).toString(), 300f, y, p)
        }
        text(song.title, h - 190f, 50f, 700, 0xFF)
        text(song.artist, h - 125f, 40f, 400, 0xB3)

        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
