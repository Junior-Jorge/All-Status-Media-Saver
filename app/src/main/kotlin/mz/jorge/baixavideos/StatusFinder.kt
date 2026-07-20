package mz.jorge.baixavideos

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import java.io.File

data class StatusMedia(val file: File, val isVideo: Boolean)

/** Encontra os status (vídeos e fotos) do WhatsApp guardados no telefone. */
object StatusFinder {

    private val statusFolders = listOf(
        "WhatsApp/Media/.Statuses",
        "Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
    )

    fun hasPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }

    fun scan(): List<StatusMedia> {
        val storage = Environment.getExternalStorageDirectory()
        val found = mutableListOf<StatusMedia>()
        for (folder in statusFolders) {
            val dir = File(storage, folder)
            if (!dir.isDirectory) continue
            dir.listFiles()?.forEach { file ->
                if (!file.isFile) return@forEach
                when (file.extension.lowercase()) {
                    "mp4", "3gp" -> found.add(StatusMedia(file, isVideo = true))
                    "jpg", "jpeg", "png" -> found.add(StatusMedia(file, isVideo = false))
                }
            }
        }
        return found.sortedByDescending { it.file.lastModified() }
    }
}
