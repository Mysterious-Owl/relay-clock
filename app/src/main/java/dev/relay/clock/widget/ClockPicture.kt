package dev.relay.clock.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import kotlin.math.max

/** The time widget's background picture: a small private copy, so the original can be moved or deleted. */
object ClockPicture {
    private const val SIDE = 900
    private var cached: Pair<Long, Bitmap>? = null

    private fun file(ctx: Context) = File(ctx.applicationContext.createDeviceProtectedStorageContext().filesDir, "clock_widget.jpg")

    /** Slow; call off the main thread. False when the file is not a picture we can read. */
    fun save(ctx: Context, uri: Uri): Boolean = runCatching {
        val picked = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val by = max(info.size.width, info.size.height) / SIDE.toFloat()
            if (by > 1) d.setTargetSize((info.size.width / by).toInt().coerceAtLeast(1), (info.size.height / by).toInt().coerceAtLeast(1))
        }
        val out = Bitmap.createBitmap(picked.width, picked.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.BLACK)
            drawBitmap(picked, 0f, 0f, null)
            drawColor(0x59000000) // darkened so white text stays readable on any picture
        }
        file(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    }.getOrDefault(false)

    /** Deletes our copy, so a picture that was taken off the widget does not stay on the phone. */
    @Synchronized
    fun clear(ctx: Context) {
        file(ctx).delete()
        cached = null
    }

    @Synchronized
    fun load(ctx: Context): Bitmap? {
        val f = file(ctx)
        val stamp = f.lastModified()
        cached?.let { if (it.first == stamp) return it.second }
        return BitmapFactory.decodeFile(f.path)?.also { cached = stamp to it }
    }

    /** Black or white, whichever reads better on [background]. */
    fun inkOn(background: Int): Int {
        val c = Color.valueOf(background)
        return if (Color.alpha(background) > 128 && c.luminance() > 0.35f) 0xFF1B1D24.toInt() else Color.WHITE
    }
}
