package com.monespace.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Copies réduites des dessins et des références : l'original dans la galerie n'est jamais modifié. */
class DrawingFiles(private val context: Context, private val name: String = "dessins") {
    private val folder get() = File(context.filesDir, name).apply { mkdirs() }
    private fun file(id: String) = File(folder, "$id.jpg")

    /** Lève une [IOException] si l'image est illisible. */
    fun import(uri: Uri, id: String) {
        val source = decode(uri)
        val ratio = MAX_SIDE.toFloat() / max(source.width, source.height)
        val small = if (ratio >= 1) source
        else source.scale(max(1, (source.width * ratio).toInt()), max(1, (source.height * ratio).toInt()))
        // Un dessin exporté sans fond deviendrait noir en JPEG.
        val page = Bitmap.createBitmap(small.width, small.height, Bitmap.Config.ARGB_8888)
        Canvas(page).apply {
            drawColor(Color.WHITE)
            drawBitmap(small, 0f, 0f, null)
        }
        file(id).outputStream().use { page.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun decode(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                // Les planches peuvent être immenses : on réduit dès la lecture.
                decoder.setTargetSampleSize(max(1, max(info.size.width, info.size.height) / MAX_SIDE))
            }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
        options.inSampleSize = max(1, max(options.outWidth, options.outHeight) / MAX_SIDE)
        options.inJustDecodeBounds = false
        return context.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Image illisible")
    }

    fun load(id: String, maxSide: Int): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file(id).path, options)
        options.inSampleSize = max(1, max(options.outWidth, options.outHeight) / maxSide)
        options.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(file(id).path, options)
    }

    fun delete(id: String) {
        file(id).delete()
    }

    /** Largeur et hauteur, null si l'image n'existe plus. */
    fun size(id: String): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file(id).path, options)
        return if (options.outWidth > 0) options.outWidth to options.outHeight else null
    }

    companion object {
        const val REFERENCES = "references"
        private const val MAX_SIDE = 2048
    }
}
