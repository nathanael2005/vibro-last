package com.example.util

import android.content.Context
import com.example.model.Product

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

fun compressImageUri(context: Context, uri: android.net.Uri): ByteArray? {
    return try {
        val contentResolver = context.contentResolver
        val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null

        val options = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, options)

        var width = options.outWidth
        var height = options.outHeight
        if (width <= 0 || height <= 0) {
            return rawBytes
        }

        var inSampleSize = 1
        val maxDimension = 1080
        while (width / 2 >= maxDimension || height / 2 >= maxDimension) {
            width /= 2
            height /= 2
            inSampleSize *= 2
        }

        val optionsForBitmap = android.graphics.BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
        }
        val bitmap = android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, optionsForBitmap)

        if (bitmap != null) {
            val outputStream = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 72, outputStream)
            val bytes = outputStream.toByteArray()
            bitmap.recycle()
            bytes
        } else {
            rawBytes
        }
    } catch (e: Throwable) {
        android.util.Log.e("ImageUtils", "Error compressing image bytes safely", e)
        null
    }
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
