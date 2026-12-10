package com.habitztrackz.app.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class AppStorageUsage(
    val databaseBytes: Long,
    val journalPhotosBytes: Long,
    val autoBackupsBytes: Long,
    val journalPhotoCount: Int,
    val autoBackupCount: Int
) {
    val totalBytes: Long get() = databaseBytes + journalPhotosBytes + autoBackupsBytes
}

object ImageAndStorageHelper {

    private const val MAX_DIMENSION = 1440
    private const val JPEG_QUALITY = 80

    fun journalPhotosDir(context: Context): File =
        File(context.filesDir, "journal_photos").apply { mkdirs() }

    fun habitImagesDir(context: Context): File =
        File(context.filesDir, "habit_images").apply { mkdirs() }

    fun alarmWallpapersDir(context: Context): File =
        File(context.filesDir, "alarm_wallpapers").apply { mkdirs() }

    fun autoBackupsDir(context: Context): File =
        File(context.filesDir, "backups/auto").apply { mkdirs() }

    fun manualBackupsDir(context: Context): File =
        File(context.filesDir, "backups/manual").apply { mkdirs() }

    fun exportsDir(context: Context): File =
        File(context.filesDir, "exports").apply { mkdirs() }

    /**
     * Copies and compresses an image from [sourceUri] into app-managed private storage.
     */
    fun compressAndStoreImage(
        context: Context,
        sourceUri: Uri,
        targetDir: File = journalPhotosDir(context)
    ): String? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, boundsOpts)
        }
        val sampleSize = computeSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, MAX_DIMENSION)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = context.contentResolver.openInputStream(sourceUri)?.use { input ->
            BitmapFactory.decodeStream(input, null, decodeOpts)
        } ?: return null

        val scaled = scaleDownIfNeeded(bitmap, MAX_DIMENSION)
        val destFile = File(targetDir, "img_${UUID.randomUUID()}.jpg")
        FileOutputStream(destFile).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()
        destFile.absolutePath
    }.getOrNull()

    fun calculateStorageUsage(context: Context): AppStorageUsage {
        val dbFile = context.getDatabasePath("habitztrackz_v1.db")
        val dbWal = File("${dbFile.absolutePath}-wal")
        val dbShm = File("${dbFile.absolutePath}-shm")
        val dbSize = listOf(dbFile, dbWal, dbShm).sumOf { if (it.exists()) it.length() else 0L }

        val photos = journalPhotosDir(context).listFiles()?.filter { it.isFile }.orEmpty()
        val habitImgs = habitImagesDir(context).listFiles()?.filter { it.isFile }.orEmpty()
        val backups = autoBackupsDir(context).listFiles()?.filter { it.isFile }.orEmpty()

        return AppStorageUsage(
            databaseBytes = dbSize,
            journalPhotosBytes = photos.sumOf { it.length() } + habitImgs.sumOf { it.length() },
            autoBackupsBytes = backups.sumOf { it.length() },
            journalPhotoCount = photos.size,
            autoBackupCount = backups.size
        )
    }

    fun formatBytes(bytes: Long): String {
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format("%.2f MB", bytes / mb)
            bytes >= kb -> String.format("%.1f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private fun computeSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        var w = width
        var h = height
        while (w / 2 >= maxDim || h / 2 >= maxDim) {
            w /= 2
            h /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        if (maxSide <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
