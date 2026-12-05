package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

data class DecodedImage(
    val mimeType: String,
    val bytes: ByteArray,
    val width: Int,
    val height: Int
)

object ImageUtils {

    fun uriToDataUri(context: Context, uri: Uri, maxDimension: Int = 1600): Pair<String, String>? {
        val displayName = queryDisplayName(context, uri) ?: "imagen_${System.currentTimeMillis()}.jpg"
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: return null

        val mime = context.contentResolver.getType(uri)?.lowercase() ?: "image/jpeg"
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)

        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val needsResize = max(bounds.outWidth, bounds.outHeight) > maxDimension
        val isSupportedWebFormat = mime == "image/jpeg" || mime == "image/png" || mime == "image/webp"

        val finalMime: String
        val finalBytes: ByteArray

        if (!needsResize && isSupportedWebFormat) {
            finalMime = mime
            finalBytes = rawBytes
        } else {
            val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return null

            val scaled = scaleBitmapIfNeeded(decoded, maxDimension)
            val baos = ByteArrayOutputStream()
            val usePng = mime == "image/png"
            if (usePng) {
                scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
                finalMime = "image/png"
            } else {
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                finalMime = "image/jpeg"
            }
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()
            finalBytes = baos.toByteArray()
        }

        val b64 = Base64.encodeToString(finalBytes, Base64.NO_WRAP)
        return displayName to "data:$finalMime;base64,$b64"
    }

    fun decodeDataUri(dataUri: String): DecodedImage? {
        if (!dataUri.startsWith("data:", ignoreCase = true)) return null
        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0) return null

        val header = dataUri.substring(5, commaIdx)
        val mime = header.substringBefore(';').ifBlank { "image/png" }.lowercase()
        val payload = dataUri.substring(commaIdx + 1)
        val bytes = try {
            Base64.decode(payload, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            return null
        }

        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val width = if (opts.outWidth > 0) opts.outWidth else 500
        val height = if (opts.outHeight > 0) opts.outHeight else 300
        return DecodedImage(mime, bytes, width, height)
    }

    fun decodeDataUriToBitmap(dataUri: String): Bitmap? {
        val decoded = decodeDataUri(dataUri) ?: return null
        return BitmapFactory.decodeByteArray(decoded.bytes, 0, decoded.bytes.size)
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) return cursor.getString(idx)
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun calculateSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while ((width / inSampleSize) > maxDim * 2 || (height / inSampleSize) > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleBitmapIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / largest.toFloat()
        val newW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
        val newH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
