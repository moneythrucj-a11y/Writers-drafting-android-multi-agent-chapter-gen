package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * Stores generated cover art, character portraits, and chapter illustrations in app-private storage
 * so Firestore documents stay well below the 1 MB limit while enabling rich PDF/EPUB/HTML exports.
 */
class ArtworkStorage(context: Context) {
    private val appContext = context.applicationContext
    private val rootDir: File = File(appContext.filesDir, "artwork").apply { mkdirs() }

    private fun novelDir(novelId: String): File =
        File(rootDir, novelId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")).apply { mkdirs() }

    fun resolveFile(novelId: String, fileName: String): File? {
        if (novelId.isBlank() || fileName.isBlank()) return null
        val sanitizedName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val file = File(novelDir(novelId), sanitizedName)
        return if (file.exists() && file.length() > 0L) file else null
    }

    suspend fun saveBitmap(
        novelId: String,
        fileName: String,
        bitmap: Bitmap,
        quality: Int = 88
    ): String = withContext(Dispatchers.IO) {
        val sanitizedName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val dest = File(novelDir(novelId), sanitizedName)
        FileOutputStream(dest).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.flush()
        }
        sanitizedName
    }

    suspend fun loadBitmap(novelId: String, fileName: String): Bitmap? = withContext(Dispatchers.IO) {
        val file = resolveFile(novelId, fileName) ?: return@withContext null
        try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun loadJpegBytes(novelId: String, fileName: String, maxDimension: Int = 1024): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = resolveFile(novelId, fileName) ?: return@withContext null
            try {
                val decoded = BitmapFactory.decodeFile(file.absolutePath) ?: return@withContext null
                val scale = maxOf(decoded.width, decoded.height).let { largest ->
                    if (largest > maxDimension) maxDimension.toFloat() / largest.toFloat() else 1f
                }
                val finalBmp = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else decoded
                ByteArrayOutputStream().use { baos ->
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    if (finalBmp !== decoded) finalBmp.recycle()
                    decoded.recycle()
                    baos.toByteArray()
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun loadBase64DataUri(novelId: String, fileName: String): String? {
        val bytes = loadJpegBytes(novelId, fileName, maxDimension = 900) ?: return null
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:image/jpeg;base64,$encoded"
    }

    suspend fun deleteNovelArtwork(novelId: String) = withContext(Dispatchers.IO) {
        val dir = File(rootDir, novelId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_"))
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }
}
