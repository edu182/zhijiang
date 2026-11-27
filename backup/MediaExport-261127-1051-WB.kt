package cn.paperforge.lite

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream

/**
 * 导出到本地下载目录。
 * Android 10+ 使用 MediaStore；Android 9 及以下使用 WRITE_EXTERNAL_STORAGE（已在 Manifest 限制 maxSdkVersion=28）。
 * 导入走系统文件选择器（SAF），现代系统无需任何存储权限。
 */
object MediaExport {

    fun saveToDownloads(context: Context, name: String, mime: String, bytes: ByteArray): String? {
        val safeName = name.replace(Regex("[^\\w\\-. ]"), "_").take(120)
        if (safeName.isBlank()) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PaperForgeLite")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            return try {
                resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                safeName
            } catch (_: Exception) {
                resolver.delete(uri, null, null)
                null
            }
        }

        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "PaperForgeLite",
        )
        if (!dir.exists() && !dir.mkdirs()) return null
        return try {
            File(dir, safeName).writeBytes(bytes)
            safeName
        } catch (_: Exception) {
            null
        }
    }

    fun copyUriToCache(context: Context, uri: Uri, index: Int): File? {
        val extension = when (context.contentResolver.getType(uri)) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic" -> "heic"
            else -> "jpg"
        }
        val file = File(context.cacheDir, "import_${System.currentTimeMillis()}_${index}.$extension")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(file).use { output -> input.copyTo(output) }
            } ?: return null
            file
        } catch (_: Exception) {
            null
        }
    }
}
