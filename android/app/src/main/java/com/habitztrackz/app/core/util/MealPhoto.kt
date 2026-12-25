package com.habitztrackz.app.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Meal photos for the Nutrition assistant. The picture is made small and saved again as a new JPEG, which also
 * leaves out the location and other camera details. The app keeps no copy.
 */
object MealPhoto {
    private const val MAX_SIDE = 1280
    private const val DIR = "meal_photos"

    /** A private file for the camera app to write to. Older ones are removed. */
    fun newCameraTarget(context: Context): Uri {
        val dir = File(context.cacheDir, DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(dir, "meal_${System.currentTimeMillis()}.jpg"))
    }

    fun clearCameraFiles(context: Context) {
        File(context.cacheDir, DIR).listFiles()?.forEach { it.delete() }
    }

    /** A small JPEG of the picture at [uri], turned the right way up; null when it can't be read. */
    suspend fun load(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > MAX_SIDE) {
                    val scale = MAX_SIDE.toFloat() / longest
                    decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
                }
            }
            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                bitmap.recycle()
                out.toByteArray()
            }
        }.getOrNull()
    }
}
