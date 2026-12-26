package io.github.mrramdn.sevendy.intake

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_SIDE = 2000

/** A phone screen is about 900 wide after shrinking. Below this, the letters of a long screenshot are too small. */
private const val MIN_WIDTH = 400
private const val MAX_BYTES = 4 * 1024 * 1024

/** Every picture fits with the first one, except perhaps one that is all noise. */
private val JPEG_QUALITIES = listOf(85, 70, 50)

sealed interface LoadedPicture {
    class Ready(val jpeg: ByteArray) : LoadedPicture

    /** A long screenshot. The user has to cut out the announcement first. */
    data object TooLong : LoadedPicture
    data object Unreadable : LoadedPicture
}

/** Makes a picture ready to send: small enough, upright, and always a JPEG. */
object Picture {

    suspend fun load(context: Context, uri: Uri): LoadedPicture = withContext(Dispatchers.IO) {
        try {
            val copy = File.createTempFile("picture", null, context.cacheDir)
            try {
                copyTo(copy, context, uri)
                toJpeg(copy)
            } finally {
                copy.delete()
            }
        } catch (e: IOException) {
            LoadedPicture.Unreadable
        } catch (e: RuntimeException) {
            // The app that owns the picture answers here, and its own errors arrive as exceptions of any kind.
            LoadedPicture.Unreadable
        }
    }

    /** The permission to read [uri] can end at any moment, so the bytes are copied before anything else. */
    private fun copyTo(copy: File, context: Context, uri: Uri) {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("no picture")
        input.use { from ->
            copy.outputStream().use { to -> from.copyTo(to) }
        }
    }

    private fun toJpeg(file: File): LoadedPicture {
        // Reads only the size, because a photo of 100 megapixels does not fit in memory.
        val size = BitmapFactory.Options()
        size.inJustDecodeBounds = true
        BitmapFactory.decodeFile(file.path, size)
        val longest = maxOf(size.outWidth, size.outHeight)
        val shortest = minOf(size.outWidth, size.outHeight)
        if (longest > MAX_SIDE && shortest.toLong() * MAX_SIDE / longest < MIN_WIDTH) return LoadedPicture.TooLong

        val picture = decodeSmall(file, longest) ?: return LoadedPicture.Unreadable
        val upright = shrinkAndTurn(picture, orientationOf(file))
        // JPEG has no transparency and would turn it black, and with it any black text on top.
        val page = Bitmap.createBitmap(upright.width, upright.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(page)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(upright, 0f, 0f, null)
        return compress(page)
    }

    /** Skips pixels while decoding, as long as enough of them are left. */
    private fun decodeSmall(file: File, longest: Int): Bitmap? {
        val options = BitmapFactory.Options()
        options.inSampleSize = 1
        while (longest / (options.inSampleSize * 2) >= MAX_SIDE) {
            options.inSampleSize *= 2
        }
        return BitmapFactory.decodeFile(file.path, options)
    }

    private fun orientationOf(file: File): Int = try {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (e: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun shrinkAndTurn(picture: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        val longest = maxOf(picture.width, picture.height)
        if (longest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / longest
            matrix.postScale(scale, scale)
        }
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
        }
        return Bitmap.createBitmap(picture, 0, 0, picture.width, picture.height, matrix, true)
    }

    private fun compress(page: Bitmap): LoadedPicture {
        for (quality in JPEG_QUALITIES) {
            val jpeg = ByteArrayOutputStream()
            page.compress(Bitmap.CompressFormat.JPEG, quality, jpeg)
            if (jpeg.size() <= MAX_BYTES) return LoadedPicture.Ready(jpeg.toByteArray())
        }
        return LoadedPicture.Unreadable
    }
}
