package mz.jorge.baixavideos

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Salva ficheiros na pasta pública Downloads/BaixaVideos, com progresso. */
object Saver {

    fun sanitizeFileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\n\r]"""), "_").take(80).trim().ifEmpty { "video" }

    /** Baixa um URL direto e salva em Downloads/BaixaVideos. Devolve o nome do ficheiro. */
    fun downloadUrl(
        context: Context,
        fileUrl: String,
        fileName: String,
        mime: String,
        onProgress: (Float) -> Unit,
    ): String {
        val request = okhttp3.Request.Builder()
            .url(fileUrl)
            .header("User-Agent", USER_AGENT)
            .build()
        VideoFetcher.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw Exception("Falha no download (HTTP ${response.code})")
            val body = response.body ?: throw Exception("Resposta vazia do servidor")
            saveStream(context, body.byteStream(), body.contentLength(), fileName, mime, onProgress)
        }
        return fileName
    }

    /** Copia um ficheiro local (ex.: status do WhatsApp) para Downloads/BaixaVideos. */
    fun saveLocalFile(context: Context, source: File, mime: String) {
        source.inputStream().use { input ->
            saveStream(context, input, source.length(), source.name, mime) { }
        }
    }

    fun saveStream(
        context: Context,
        input: InputStream,
        totalBytes: Long,
        fileName: String,
        mime: String,
        onProgress: (Float) -> Unit,
    ) {
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BaixaVideos")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw Exception("Não foi possível criar o ficheiro em Downloads")
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    copyWithProgress(input, output, totalBytes, onProgress)
                } ?: throw Exception("Não foi possível escrever o ficheiro")
            } finally {
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "BaixaVideos",
            ).apply { mkdirs() }
            File(dir, fileName).outputStream().use { output ->
                copyWithProgress(input, output, totalBytes, onProgress)
            }
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer, 0, n)
            done += n
            if (totalBytes > 0) onProgress(done.toFloat() / totalBytes)
        }
    }
}
