package com.example.nimittam.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream

object ImageUtils {

    const val INFERENCE_IMAGE_WIDTH = 768
    const val INFERENCE_IMAGE_HEIGHT = 768
    const val INFERENCE_QUALITY = 75
    const val MAX_IMAGE_SIZE_BYTES = 10 * 1024 * 1024L
    const val MAX_DISPLAY_SIZE_BYTES = 20 * 1024 * 1024L
    private const val MAX_DECODE_DIMENSION = 2048
    private const val MIN_DIMENSION = 64
    private const val LRU_CACHE_SIZE = 20

    private val ALLOWED_MIME_TYPES = setOf("image/jpeg", "image/png", "image/webp")

    private val compressedCache = object : LinkedHashMap<Uri, String>(LRU_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Uri, String>): Boolean =
            size > LRU_CACHE_SIZE
    }

    data class ValidationResult(val valid: Boolean, val error: String?)

    fun validateImage(context: Context, uri: Uri, forDisplay: Boolean = false): ValidationResult {
        val mimeType = context.contentResolver.getType(uri)
        if (mimeType == null || mimeType !in ALLOWED_MIME_TYPES) {
            return ValidationResult(false, "Unsupported image type: $mimeType")
        }

        val sizeBytes = try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { fd ->
                fd.statSize
            } ?: -1L
        } catch (e: Exception) {
            -1L
        }

        val maxSize = if (forDisplay) MAX_DISPLAY_SIZE_BYTES else MAX_IMAGE_SIZE_BYTES
        if (sizeBytes > maxSize) {
            val sizeMb = sizeBytes / (1024.0 * 1024.0)
            return ValidationResult(false, "Image too large: %.1f MB (max %d MB)".format(sizeMb, maxSize / (1024 * 1024)))
        }

        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, options)
            }
        } catch (_: Exception) {}

        if (options.outWidth <= 0 || options.outHeight <= 0) {
            return ValidationResult(false, "Could not decode image dimensions")
        }

        return ValidationResult(true, null)
    }

    fun compressForInference(context: Context, uri: Uri): String? {
        compressedCache[uri]?.let { path ->
            if (File(path).exists()) return path
        }

        val mimeType = context.contentResolver.getType(uri)

        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, opts)
            }
        } catch (e: Exception) {
            DebugLogger.e("ImageUtils: Failed to decode bounds: ${e.message}")
            return null
        }

        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null

        val sampleSize = computeSampleSize(opts.outWidth, opts.outHeight, MAX_DECODE_DIMENSION)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input, null, decodeOpts)
            }
        } catch (e: Exception) {
            DebugLogger.e("ImageUtils: Failed to decode: ${e.message}")
            return null
        } ?: return null

        val rotation = getExifRotation(context, uri, mimeType)
        val rotated = if (rotation != 0) {
            Matrix().apply { postRotate(rotation.toFloat()) }
                .let { matrix -> Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true) }
        } else bitmap

        val finalBitmap = scaleDown(rotated, INFERENCE_IMAGE_WIDTH, INFERENCE_IMAGE_HEIGHT)

        val outFile = File(context.cacheDir, "img_${System.nanoTime()}.jpg")
        try {
            FileOutputStream(outFile).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, INFERENCE_QUALITY, out)
            }
        } catch (e: Exception) {
            DebugLogger.e("ImageUtils: Failed to compress: ${e.message}")
            if (rotated != bitmap) rotated.recycle()
            if (finalBitmap != rotated) finalBitmap.recycle()
            bitmap.recycle()
            return null
        }

        if (rotated != bitmap) rotated.recycle()
        if (finalBitmap != rotated) finalBitmap.recycle()
        bitmap.recycle()

        val path = outFile.absolutePath
        compressedCache[uri] = path
        DebugLogger.d("ImageUtils: Compressed to $path (${outFile.length()} bytes)")
        return path
    }

    fun getCompressedPath(uri: Uri): String? = compressedCache[uri]

    private fun computeSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    private fun scaleDown(bitmap: Bitmap, maxW: Int, maxH: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxW && h <= maxH) return bitmap

        val ratio = minOf(maxW.toFloat() / w, maxH.toFloat() / h)
        val newW = (w * ratio).toInt().coerceAtLeast(MIN_DIMENSION)
        val newH = (h * ratio).toInt().coerceAtLeast(MIN_DIMENSION)

        if (newW == w && newH == h) return bitmap
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }

    private fun getExifRotation(context: Context, uri: Uri, mimeType: String?): Int {
        if (mimeType != "image/jpeg") return 0
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            } ?: 0
        } catch (e: Exception) {
            0
        }
    }
}
