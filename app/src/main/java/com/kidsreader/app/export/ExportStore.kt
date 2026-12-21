package com.kidsreader.app.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

data class SavedExport(
    val uri: Uri?,
    val displayPath: String,
    val fileName: String,
)

/**
 * 把导出字节保存到用户可见位置：
 * - Android 10+：MediaStore Downloads/小字库/（无需存储权限）；
 * - Android 8/9：应用外部文档目录/小字库/（无需运行时权限）。
 */
object ExportStore {

    fun save(context: Context, fileName: String, mimeType: String, bytes: ByteArray): SavedExport {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/小字库")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法在下载目录创建文件")
            try {
                val out = resolver.openOutputStream(uri) ?: throw IOException("无法写入下载文件")
                out.use { it.write(bytes) }
                val done = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                try {
                    resolver.delete(uri, null, null)
                } catch (_: Exception) {
                }
                throw e
            }
            return SavedExport(uri, "下载/小字库/$fileName", fileName)
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
            val dir = File(base, "小字库").apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            return SavedExport(Uri.fromFile(file), file.absolutePath, fileName)
        }
    }
}
