package com.onegoal.mcq.data.ai

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * Turns a picked or captured photo into a JPEG small enough to upload quickly and to stay under
 * server upload limits (about 1600 px on the long side), keeping text in the photo readable.
 * Camera photos are turned upright using their EXIF orientation.
 */
class AskImageEncoder(private val resolver: ContentResolver) {

    suspend fun encode(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: return@withContext null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@withContext null

        val scale = MAX_SIDE.toFloat() / max(decoded.width, decoded.height)
        val matrix = Matrix()
        if (scale < 1f) matrix.postScale(scale, scale)
        val degrees = rotation(uri)
        if (degrees != 0) matrix.postRotate(degrees.toFloat())

        val bitmap = if (matrix.isIdentity) decoded else Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        try {
            ByteArrayOutputStream().use { out ->
                var quality = 85
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                while (out.size() > MAX_BYTES && quality > 50) {
                    out.reset()
                    quality -= 15
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                }
                out.toByteArray()
            }
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }

    private fun rotation(uri: Uri): Int = runCatching {
        resolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
    }.getOrDefault(0)

    private companion object {
        const val MAX_SIDE = 1600
        const val MAX_BYTES = 900 * 1024
    }
}
