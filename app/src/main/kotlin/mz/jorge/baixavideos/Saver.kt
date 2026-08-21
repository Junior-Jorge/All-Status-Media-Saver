package mz.jorge.baixavideos

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/** Guarda ficheiros na pasta pública Downloads/BaixaVideos, com progresso. */
object Saver {

    const val FOLDER = "BaixaVideos"
    private const val MAX_NAME_LENGTH = 80

    // Proibidos em FAT/exFAT (cartões SD). Uma lista de chars em vez de uma
    // regex: o conjunto fica óbvio e não há escapes para enganar ninguém.
    private val illegalCharacters = charArrayOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    /**
     * Transforma um título arbitrário num nome de ficheiro seguro.
     *
     * Substitui caracteres proibidos e de controlo, remove pontos iniciais (que
     * criariam ficheiros ocultos) e corta o comprimento sem partir emoji ao meio.
     */
    fun sanitizeFileName(name: String): String {
        val cleaned = buildString(name.length) {
            for (character in name) {
                append(
                    if (character in illegalCharacters || character.isISOControl()) '_' else character
                )
            }
        }.trim().trimStart('.').trim()
        if (cleaned.isEmpty()) return "video"

        val limited = if (cleaned.length <= MAX_NAME_LENGTH) {
            cleaned
        } else {
            // Não corta entre os dois chars de um par substituto (emoji).
            val end = if (Character.isHighSurrogate(cleaned[MAX_NAME_LENGTH - 1])) {
                MAX_NAME_LENGTH - 1
            } else {
                MAX_NAME_LENGTH
            }
            cleaned.substring(0, end)
        }
        return limited.trim().ifEmpty { "video" }
    }

    /**
     * Baixa um URL direto para Downloads/BaixaVideos.
     * Devolve o nome com que o ficheiro ficou realmente guardado — o MediaStore
     * acrescenta " (1)" quando já existe um ficheiro com o mesmo nome.
     */
    fun downloadUrl(
        context: Context,
        fileUrl: String,
        fileName: String,
        mime: String,
        referer: String,
        onProgress: (Float) -> Unit,
    ): String {
        val request = okhttp3.Request.Builder()
            .url(fileUrl)
            // Sem Referer da origem, os CDN de vídeo respondem 403 e o download
            // falhava depois de a extração do link já ter corrido bem.
            .header("Referer", referer)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "video/mp4,video/*;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9,pt;q=0.8")
            .build()
        return VideoFetcher.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception(VideoFetcher.httpErrorMessage(response.code, "O servidor do vídeo"))
            }
            val body = response.body ?: throw Exception("Resposta vazia do servidor")
            saveStream(context, body.byteStream(), body.contentLength(), fileName, mime, onProgress)
        }
    }

    /** Copia um status (URI do SAF) para Downloads/BaixaVideos. */
    fun saveDocument(context: Context, source: Uri, fileName: String, mime: String): String {
        val size = context.contentResolver.openAssetFileDescriptor(source, "r")
            ?.use { it.length }
            ?: -1L
        val input = context.contentResolver.openInputStream(source)
            ?: throw Exception("Não foi possível abrir o status")
        return input.use { saveStream(context, it, size, fileName, mime) {} }
    }

    /** Devolve o nome final do ficheiro guardado. */
    fun saveStream(
        context: Context,
        input: InputStream,
        totalBytes: Long,
        fileName: String,
        mime: String,
        onProgress: (Float) -> Unit,
    ): String = if (Build.VERSION.SDK_INT >= 29) {
        saveViaMediaStore(context, input, totalBytes, fileName, mime, onProgress)
    } else {
        saveViaFile(input, totalBytes, fileName, onProgress)
    }

    // O chamador já verifica a versão, mas o lint não atravessa a fronteira da função.
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveViaMediaStore(
        context: Context,
        input: InputStream,
        totalBytes: Long,
        fileName: String,
        mime: String,
        onProgress: (Float) -> Unit,
    ): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw Exception("Não foi possível criar o ficheiro em Downloads")

        try {
            resolver.openOutputStream(uri)?.use { output ->
                copyWithProgress(input, output, totalBytes, onProgress)
            } ?: throw Exception("Não foi possível escrever o ficheiro")
        } catch (t: Throwable) {
            // Só se publica o que ficou completo. Antes, um erro a meio (rede caiu,
            // ou o download foi cancelado) deixava um MP4 truncado em Downloads com
            // ar de download bem-sucedido, porque o IS_PENDING=0 estava no finally.
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }

        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return actualDisplayName(context, uri) ?: fileName
    }

    private fun saveViaFile(
        input: InputStream,
        totalBytes: Long,
        fileName: String,
        onProgress: (Float) -> Unit,
    ): String {
        @Suppress("DEPRECATION")
        val dir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            FOLDER,
        ).apply { mkdirs() }

        val target = uniqueFile(dir, fileName)
        try {
            target.outputStream().use { output ->
                copyWithProgress(input, output, totalBytes, onProgress)
            }
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
        return target.name
    }

    /** Evita sobrescrever: "video.mp4" -> "video (1).mp4", como faz o MediaStore. */
    private fun uniqueFile(dir: File, fileName: String): File {
        val base = fileName.substringBeforeLast('.', fileName)
        val extension = fileName.substringAfterLast('.', "")
        val suffix = if (extension.isEmpty()) "" else ".$extension"

        var candidate = File(dir, fileName)
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$suffix")
            counter++
        }
        return candidate
    }

    private fun actualDisplayName(context: Context, uri: Uri): String? =
        context.contentResolver
            .query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit,
    ) {
        val buffer = ByteArray(64 * 1024)
        var done = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            output.write(buffer, 0, read)
            done += read
            if (totalBytes > 0) onProgress(done.toFloat() / totalBytes)
        }
        output.flush()
    }
}
