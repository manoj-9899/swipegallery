package com.manoj.swipegallery.data

import android.content.Context
import coil.ImageLoader
import coil.memory.MemoryCache
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

object FormatUtils {

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val kb = 1024.0
        if (bytes < kb) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        val exp = ((ln(bytes.toDouble()) / ln(kb)).toInt() - 1).coerceIn(0, units.lastIndex)
        val value = bytes / kb.pow(exp + 1)
        return when {
            exp == 0 -> String.format(Locale.US, "%.0f %s", value, units[exp])
            value >= 100 -> String.format(Locale.US, "%.0f %s", value, units[exp])
            else -> String.format(Locale.US, "%.1f %s", value, units[exp])
        }
    }

    fun formatPhotoDate(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return ""
        val formatter = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        return formatter.format(Date(timestampMillis))
    }
}

/**
 * Memory-safe Coil ImageLoader tuned for high-resolution local MediaStore photos.
 * Caps memory cache to avoid OOM on large camera rolls while keeping card transitions fluid.
 */
object SwipeImageLoaderProvider {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        return instance ?: synchronized(this) {
            instance ?: ImageLoader.Builder(context.applicationContext)
                .memoryCache {
                    MemoryCache.Builder(context.applicationContext)
                        .maxSizePercent(0.18)
                        .build()
                }
                .diskCache(null) // MediaStore photos are already local files on device storage
                .respectCacheHeaders(false)
                .build()
                .also { instance = it }
        }
    }
}
