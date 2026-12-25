package com.omnivault.explorer.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Lightweight in-memory LRU thumbnail loader for local images and videos.
 */
object ThumbnailLoader {

    private val cache = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun load(path: String, isVideo: Boolean, targetSize: Int = 140): Bitmap? {
        cache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            val f = File(path)
            if (!f.exists() || !f.isFile) return@withContext null
            val bmp = try {
                if (isVideo) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(path)
                        val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        frame?.let { scaleCenterCrop(it, targetSize) }
                    } finally {
                        retriever.release()
                    }
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > targetSize * 2 && bounds.outHeight / sample > targetSize * 2) {
                        sample *= 2
                    }
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeFile(path, opts)?.let { scaleCenterCrop(it, targetSize) }
                }
            } catch (_: Throwable) {
                null
            }
            if (bmp != null) cache.put(path, bmp)
            bmp
        }
    }

    private fun scaleCenterCrop(src: Bitmap, size: Int): Bitmap {
        val minDim = minOf(src.width, src.height)
        val x = (src.width - minDim) / 2
        val y = (src.height - minDim) / 2
        val square = Bitmap.createBitmap(src, x, y, minDim, minDim)
        return Bitmap.createScaledBitmap(square, size, size, true)
    }
}
