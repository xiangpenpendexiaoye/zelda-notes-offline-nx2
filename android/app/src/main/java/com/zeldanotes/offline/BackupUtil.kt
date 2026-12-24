package com.zeldanotes.offline

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BackupUtil {
    fun dataDir(context: Context): File = File(context.filesDir, "zelda-data")

    fun dataSize(context: Context): Long {
        val dir = dataDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun formatBytes(n: Long): String = when {
        n >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", n / 1024.0 / 1024.0 / 1024.0)
        n >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", n / 1024.0 / 1024.0)
        n >= 1024L -> String.format(Locale.US, "%.1f KB", n / 1024.0)
        else -> "$n B"
    }

    fun export(context: Context): String {
        val dir = dataDir(context)
        val files = if (dir.exists()) dir.walkTopDown().filter { it.isFile }.toList() else emptyList()
        if (files.isEmpty()) return I18n.s("Nothing to export yet", "暂无可导出的数据")
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val name = "ZeldaNotesBackup-$stamp.zip"
        val tmp = File(context.cacheDir, name)
        ZipOutputStream(FileOutputStream(tmp)).use { zos ->
            for (f in files) {
                val rel = f.relativeTo(dir).path.replace(File.separatorChar, '/')
                zos.putNextEntry(ZipEntry(rel))
                f.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/ZeldaNotesOffline")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return I18n.s("Unable to write to Downloads", "无法写入下载目录")
                resolver.openOutputStream(uri)?.use { out -> tmp.inputStream().use { it.copyTo(out) } }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                return I18n.s("Exported to Downloads / ZeldaNotesOffline / $name", "已导出到「下载 / ZeldaNotesOffline / $name」")
            } else {
                val outDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                outDir.mkdirs()
                val out = File(outDir, name)
                tmp.copyTo(out, overwrite = true)
                return I18n.s("Exported to ${out.absolutePath}", "已导出到 ${out.absolutePath}")
            }
        } catch (e: Exception) {
            return I18n.s("Export failed: ${e.message ?: e.javaClass.simpleName}", "导出失败：${e.message ?: e.javaClass.simpleName}")
        } finally {
            try { tmp.delete() } catch (_: Exception) {}
        }
    }

    fun reset(context: Context): Boolean {
        return try {
            val dir = dataDir(context)
            if (dir.exists()) dir.deleteRecursively()
            true
        } catch (_: Exception) {
            false
        }
    }
}
