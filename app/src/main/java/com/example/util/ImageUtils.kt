package com.example.util

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    // Bounded 4 MB thumbnail cache optimized for 4 GB low-end Android devices
    private val previewCache = object : LruCache<String, ImageBitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            return (value.width * value.height * 4).coerceAtLeast(1024)
        }
    }

    fun clearPreviewCache() {
        previewCache.evictAll()
    }

    fun trimPreviewCache(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> previewCache.evictAll()
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                previewCache.trimToSize(previewCache.maxSize() / 2)
            }
        }
    }

    fun getCachedPreview(dataUri: String, maxSizePx: Int): ImageBitmap? {
        return previewCache.get(cacheKey(dataUri, maxSizePx))
    }

    fun loadDownsampledPreview(dataUri: String, maxSizePx: Int): ImageBitmap? {
        val key = cacheKey(dataUri, maxSizePx)
        previewCache.get(key)?.let { return it }

        val commaIdx = dataUri.indexOf(',')
        if (commaIdx <= 0) return null
        val payload = dataUri.substring(commaIdx + 1)
        val bytes = try {
            Base64.decode(payload, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            return null
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = calculatePowerOfTwoSampleSize(bounds.outWidth, bounds.outHeight, maxSizePx)
        val header = dataUri.substring(5, commaIdx).lowercase()
        val useRgb565 = !header.contains("png")

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = if (useRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        val scaled = scaleBitmapIfNeeded(decoded, maxSizePx)
        if (scaled !== decoded) decoded.recycle()

        val imageBitmap = scaled.asImageBitmap()
        previewCache.put(key, imageBitmap)
        return imageBitmap
    }

    /**
     * O(1) cache key avoiding full-string `hashCode()` scans over multi-hundred-KB Base64 URIs.
     */
    private fun cacheKey(dataUri: String, maxSizePx: Int): String {
        val len = dataUri.length
        if (len <= 96) return "${maxSizePx}_${len}_$dataUri"
        val mid = len / 2
        return buildString(72) {
            append(maxSizePx)
            append('_')
            append(len)
            append('_')
            append(dataUri, 0, 20)
            append('_')
            append(dataUri, mid, (mid + 16).coerceAtMost(len))
            append('_')
            append(dataUri, len - 24, len)
        }
    }

    fun uriToDataUri(context: Context, uri: Uri, maxDimension: Int = 1080): Pair<String, String>? {
        val displayName = queryDisplayName(context, uri) ?: "imagen_${System.currentTimeMillis()}.jpg"
        val rawMime = context.contentResolver.getType(uri)?.lowercase() ?: ""
        val decodedBitmap = decodeBoundedBitmapFromUri(context, uri, maxDimension, rawMime) ?: return null

        val scaled = scaleBitmapIfNeeded(decodedBitmap, maxDimension)
        if (scaled !== decodedBitmap) {
            decodedBitmap.recycle()
        }

        val baos = ByteArrayOutputStream(32 * 1024)
        val keepPng = rawMime == "image/png" && scaled.hasAlpha()
        val finalMime: String
        if (keepPng) {
            scaled.compress(Bitmap.CompressFormat.PNG, 100, baos)
            finalMime = "image/png"
        } else {
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos)
            finalMime = "image/jpeg"
        }
        scaled.recycle()

        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return displayName to "data:$finalMime;base64,$b64"
    }

    private fun decodeBoundedBitmapFromUri(
        context: Context,
        uri: Uri,
        maxDimension: Int,
        mimeHint: String
    ): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val viaImageDecoder = try {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val w = info.size.width
                    val h = info.size.height
                    val largest = max(w, h)
                    if (largest > maxDimension && w > 0 && h > 0) {
                        val ratio = maxDimension.toFloat() / largest.toFloat()
                        val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
                        val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
                        decoder.setTargetSize(targetW, targetH)
                    }
                }
            } catch (_: Throwable) {
                null
            }
            if (viaImageDecoder != null) return viaImageDecoder
        }

        // Legacy fallback (API 26–27 or exotic providers): open bounds separately without ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val openedBounds = try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
                true
            } ?: false
        } catch (_: Throwable) {
            false
        }
        if (!openedBounds || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }

        val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        val outMime = bounds.outMimeType?.lowercase() ?: mimeHint
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = if (outMime == "image/png") Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565
        }
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Throwable) {
            null
        }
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

    /**
     * Bounded decode for print/PDF export to prevent OOM on 4K images in low-RAM devices.
     */
    fun decodeDataUriToBoundedBitmap(dataUri: String, maxDimension: Int = 1600): Bitmap? {
        val decoded = decodeDataUri(dataUri) ?: return null
        val sample = calculateSampleSize(decoded.width, decoded.height, maxDimension)
        val useRgb565 = !decoded.mimeType.contains("png")
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = if (useRgb565) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeByteArray(decoded.bytes, 0, decoded.bytes.size, opts) ?: return null
        val scaled = scaleBitmapIfNeeded(bmp, maxDimension)
        if (scaled !== bmp) bmp.recycle()
        return scaled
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

    private fun calculatePowerOfTwoSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while ((width / (inSampleSize * 2)) >= maxDim && (height / (inSampleSize * 2)) >= maxDim) {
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

@Composable
fun rememberDataUriImageBitmap(dataUri: String?, maxSizePx: Int): ImageBitmap? {
    val cached = remember(dataUri, maxSizePx) {
        if (dataUri != null) ImageUtils.getCachedPreview(dataUri, maxSizePx) else null
    }
    val state = produceState<ImageBitmap?>(initialValue = cached, key1 = dataUri, key2 = maxSizePx) {
        if (dataUri == null) {
            value = null
        } else {
            value = cached ?: withContext(Dispatchers.IO) {
                ImageUtils.loadDownsampledPreview(dataUri, maxSizePx)
            }
        }
    }
    return cached ?: state.value
}
