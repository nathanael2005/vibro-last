package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import com.example.model.Product
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ProcessedAdImage(
    val thumbBytes: ByteArray,
    val fullBytes: ByteArray,
    val localThumbPath: String,
    val localFullPath: String,
    val width: Int,
    val height: Int,
    val dhash: String,
    val blurhash: String
)

fun getThumbnailUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return trimmed
    return when {
        trimmed.contains("ik.imagekit.io") && !trimmed.contains("tr=") -> {
            val sep = if (trimmed.contains("?")) "&" else "?"
            "$trimmed${sep}tr=w-360,q-60,f-auto"
        }
        trimmed.contains("images.unsplash.com") -> {
            trimmed
                .replace(Regex("w=\\d+"), "w=360")
                .replace(Regex("q=\\d+"), "q=60")
        }
        else -> trimmed
    }
}

fun getFullImageUrl(url: String): String {
    val trimmed = url.trim()
    if (trimmed.isBlank()) return trimmed
    return when {
        trimmed.contains("ik.imagekit.io") && !trimmed.contains("tr=") -> {
            val sep = if (trimmed.contains("?")) "&" else "?"
            "$trimmed${sep}tr=w-1080,q-85,f-auto"
        }
        trimmed.contains("images.unsplash.com") -> {
            trimmed
                .replace(Regex("w=\\d+"), "w=1080")
                .replace(Regex("q=\\d+"), "q=85")
        }
        else -> trimmed
    }
}

fun resolveMediaKeyToUrl(keyOrUrl: String, supabaseUrl: String, r2PublicBaseUrl: String = ""): String {
    val trimmed = keyOrUrl.trim()
    if (trimmed.isEmpty()) return ""
    if (trimmed.startsWith("http://") || trimmed.startsWith("https://") ||
        trimmed.startsWith("content://") || trimmed.startsWith("file://")
    ) {
        return trimmed
    }
    val cleanSupa = supabaseUrl.trim().removeSuffix("/")
    return when {
        trimmed.startsWith("r2/") && r2PublicBaseUrl.isNotBlank() ->
            "${r2PublicBaseUrl.trim().removeSuffix("/")}/${trimmed.removePrefix("r2/")}"
        trimmed.startsWith("sb/") && cleanSupa.isNotEmpty() ->
            "$cleanSupa/storage/v1/object/public/${trimmed.removePrefix("sb/")}"
        cleanSupa.isNotEmpty() ->
            "$cleanSupa/storage/v1/object/public/products/$trimmed"
        else -> trimmed
    }
}

@Suppress("DEPRECATION")
fun compressBitmapToWebP(bitmap: Bitmap, quality: Int): ByteArray {
    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        Bitmap.CompressFormat.WEBP
    }
    val out = ByteArrayOutputStream()
    bitmap.compress(format, quality.coerceIn(1, 100), out)
    return out.toByteArray()
}

fun computeDHash(bitmap: Bitmap): String {
    val scaled = Bitmap.createScaledBitmap(bitmap, 9, 8, true)
    var hash = 0L
    var bit = 0
    for (y in 0 until 8) {
        for (x in 0 until 8) {
            val left = scaled.getPixel(x, y)
            val right = scaled.getPixel(x + 1, y)
            val lGray = (((left shr 16) and 0xFF) * 30 + ((left shr 8) and 0xFF) * 59 + (left and 0xFF) * 11) / 100
            val rGray = (((right shr 16) and 0xFF) * 30 + ((right shr 8) and 0xFF) * 59 + (right and 0xFF) * 11) / 100
            if (lGray > rGray) {
                hash = hash or (1L shl bit)
            }
            bit++
        }
    }
    if (scaled !== bitmap) scaled.recycle()
    return hash.toULong().toString(16).padStart(16, '0')
}

fun computeCompactColorPlaceholder(bitmap: Bitmap): String {
    val tiny = Bitmap.createScaledBitmap(bitmap, 4, 4, true)
    val sb = StringBuilder("bh:")
    for (y in 0 until 4) {
        for (x in 0 until 4) {
            val p = tiny.getPixel(x, y)
            val r = (p shr 20) and 0xF
            val g = (p shr 12) and 0xF
            val b = (p shr 4) and 0xF
            sb.append(Integer.toHexString(r))
            if (sb.length < 24) sb.append(Integer.toHexString(g))
            if (sb.length < 24) sb.append(Integer.toHexString(b))
        }
    }
    if (tiny !== bitmap) tiny.recycle()
    return sb.toString().take(25)
}

fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
        else -> return bitmap
    }
    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    if (rotated !== bitmap) bitmap.recycle()
    return rotated
}

fun scaleBitmapMaxDim(bitmap: Bitmap, maxDim: Int): Bitmap {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= maxDim && h <= maxDim) return bitmap
    val ratio = maxDim.toFloat() / maxOf(w, h).toFloat()
    val nw = (w * ratio).toInt().coerceAtLeast(1)
    val nh = (h * ratio).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, nw, nh, true)
}

fun processAdImageUri(
    context: Context,
    uri: Uri,
    minDimensionPx: Int = 480
): Result<ProcessedAdImage> {
    var tempSourceFile: File? = null
    return try {
        val resolver = context.contentResolver
        val dir = File(context.cacheDir, "ad_draft_media").apply { if (!exists()) mkdirs() }
        tempSourceFile = File(dir, "src_${UUID.randomUUID().toString().take(8)}.tmp")
        val inputStream = resolver.openInputStream(uri)
            ?: return Result.failure(Exception("Could not open the selected photo. Please try another photo."))
        inputStream.use { input ->
            FileOutputStream(tempSourceFile).use { output ->
                input.copyTo(output)
            }
        }
        if (tempSourceFile.length() <= 0L) {
            return Result.failure(Exception("The selected photo appears to be empty. Please choose another one."))
        }

        val orientation = try {
            ExifInterface(tempSourceFile.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Throwable) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(tempSourceFile.absolutePath, bounds)

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) {
            return Result.failure(Exception("This file isn't a supported photo. Please pick a JPG, PNG, or WebP image."))
        }
        val rotated90 = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270
        val effectiveW = if (rotated90) rawH else rawW
        val effectiveH = if (rotated90) rawW else rawH
        if (effectiveW < minDimensionPx && effectiveH < minDimensionPx) {
            return Result.failure(Exception("Photo is too small (${effectiveW}x${effectiveH}). Minimum ${minDimensionPx}px is required."))
        }

        var inSampleSize = 1
        var curW = rawW
        var curH = rawH
        while (curW / 2 >= 1200 || curH / 2 >= 1200) {
            curW /= 2
            curH /= 2
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        val sampled = BitmapFactory.decodeFile(tempSourceFile.absolutePath, decodeOpts)
            ?: return Result.failure(Exception("Could not read this photo. Please try another image."))

        val oriented = applyExifOrientation(sampled, orientation)
        val fullBmp = scaleBitmapMaxDim(oriented, 1080)
        val thumbBmp = scaleBitmapMaxDim(fullBmp, 400)

        val dhash = computeDHash(thumbBmp)
        val blurhash = computeCompactColorPlaceholder(thumbBmp)
        val thumbBytes = compressBitmapToWebP(thumbBmp, 75)
        val fullBytes = compressBitmapToWebP(fullBmp, 80)
        val finalW = fullBmp.width
        val finalH = fullBmp.height

        if (thumbBmp !== fullBmp) thumbBmp.recycle()
        if (fullBmp !== oriented) oriented.recycle()
        fullBmp.recycle()

        val token = UUID.randomUUID().toString().take(8)
        val thumbFile = File(dir, "${token}_thumb.webp")
        val fullFile = File(dir, "${token}_full.webp")
        FileOutputStream(thumbFile).use { it.write(thumbBytes) }
        FileOutputStream(fullFile).use { it.write(fullBytes) }

        Result.success(
            ProcessedAdImage(
                thumbBytes = thumbBytes,
                fullBytes = fullBytes,
                localThumbPath = thumbFile.absolutePath,
                localFullPath = fullFile.absolutePath,
                width = finalW,
                height = finalH,
                dhash = dhash,
                blurhash = blurhash
            )
        )
    } catch (e: Throwable) {
        android.util.Log.e("ImageUtils", "Error processing ad image", e)
        Result.failure(Exception("Could not process this photo. Please try a different image."))
    } finally {
        runCatching { tempSourceFile?.delete() }
    }
}

fun clearAdDraftMediaCache(context: Context) {
    try {
        val dir = File(context.cacheDir, "ad_draft_media")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        }
    } catch (_: Throwable) {
    }
}

fun compressImageUri(context: Context, uri: Uri): ByteArray? {
    return processAdImageUri(context, uri, minDimensionPx = 100).getOrNull()?.fullBytes
}

fun isValidImageUrl(url: String): Boolean {
    val trimmed = url.trim()
    return trimmed.isNotBlank() &&
        !trimmed.startsWith("placeholder") &&
        !trimmed.startsWith("android.resource") &&
        (trimmed.startsWith("http://") ||
            trimmed.startsWith("https://") ||
            trimmed.startsWith("content://") ||
            trimmed.startsWith("file://"))
}

fun getProductImages(product: Product): List<String> {
    val fallback = com.example.NetworkManager.getFallbackImageUrl(product.categoryId, product.title)

    val combined = buildList {
        product.imageUrls.forEach { if (isValidImageUrl(it)) add(it.trim()) }
        if (product.imageUrl.contains("||")) {
            product.imageUrl.split("||").map { it.trim() }.filter { isValidImageUrl(it) }.forEach { add(it) }
        } else if (isValidImageUrl(product.imageUrl)) {
            add(product.imageUrl.trim())
        }
    }.distinct()

    return combined.ifEmpty { listOf(fallback) }
}
