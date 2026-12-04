package com.cse489.smartlandmarks.data.system

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Prepares a picked/captured photo for create_landmark: honours EXIF rotation, downsizes, and
 * re-encodes as JPEG under the server's 2 MB limit. Re-encoding also strips EXIF metadata
 * (including the photo's own GPS tags) before anything leaves the device.
 */
object ImageCompressor {

    const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024
    private const val TARGET_BYTES = MAX_UPLOAD_BYTES - 64 * 1024
    private const val MIN_DIMENSION = 320

    suspend fun prepareForUpload(context: Context, source: Uri, maxDimension: Int = 1600): File =
        withContext(Dispatchers.IO) {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // Note: with inJustDecodeBounds, decodeStream() always returns null by design — only the
            // stream itself may be checked for null here.
            val boundsStream = resolver.openInputStream(source) ?: throw IOException("Cannot open the selected image.")
            boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("The selected file is not a supported image.")

            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
            val decoded = resolver.openInputStream(source)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: throw IOException("Could not decode the selected image.")

            val rotation = resolver.openInputStream(source)?.use(::exifRotation) ?: 0
            var bitmap = flattenOnWhite(scaleAndRotate(decoded, maxDimension, rotation))
            var bytes = encode(bitmap)
            while (bytes.size > TARGET_BYTES && max(bitmap.width, bitmap.height) > MIN_DIMENSION) {
                val smaller = bitmap.scale((bitmap.width * 0.75f).toInt(), (bitmap.height * 0.75f).toInt())
                if (smaller !== bitmap) bitmap.recycle()
                bitmap = smaller
                bytes = encode(bitmap)
            }
            bitmap.recycle()
            if (bytes.size > MAX_UPLOAD_BYTES) throw IOException("The image is too large even after compression.")

            val dir = File(context.cacheDir, "uploads").apply { mkdirs() }
            File(dir, "landmark_${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) }
        }

    private fun encode(bitmap: Bitmap): ByteArray {
        var last = ByteArray(0)
        for (quality in intArrayOf(88, 80, 70, 60, 50)) {
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            last = out.toByteArray()
            if (last.size <= TARGET_BYTES) break
        }
        return last
    }

    private fun exifRotation(input: InputStream): Int =
        when (ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }

    private fun scaleAndRotate(source: Bitmap, maxDimension: Int, rotation: Int): Bitmap {
        val scale = min(1f, maxDimension.toFloat() / max(source.width, source.height))
        if (scale == 1f && rotation == 0) return source
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postRotate(rotation.toFloat())
        }
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }

    /** JPEG has no alpha: paint transparent PNG/WebP areas white instead of black. */
    private fun flattenOnWhite(source: Bitmap): Bitmap {
        if (!source.hasAlpha()) return source
        val result = createBitmap(source.width, source.height)
        Canvas(result).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, 0f, 0f, null)
        }
        source.recycle()
        return result
    }
}
