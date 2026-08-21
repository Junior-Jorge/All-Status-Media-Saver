package mz.jorge.baixavideos

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Source { TIKTOK, FACEBOOK }

/** Estado de uma aba de download. */
class DownloadUiState {
    var url by mutableStateOf("")
    var busy by mutableStateOf(false)
    var progress by mutableStateOf(0f)
    var status by mutableStateOf("")
}

/**
 * Downloads de TikTok e Facebook.
 *
 * O trabalho corre no viewModelScope e não num rememberCoroutineScope: antes,
 * mudar de aba ou rodar o ecrã destruía a composição, cancelava a corrotina e
 * o download morria em silêncio a meio.
 */
class DownloadViewModel(application: Application) : AndroidViewModel(application) {

    val tiktok = DownloadUiState()
    val facebook = DownloadUiState()

    private val toastChannel = Channel<String>(Channel.BUFFERED)
    val toasts = toastChannel.receiveAsFlow()

    fun stateFor(source: Source): DownloadUiState = when (source) {
        Source.TIKTOK -> tiktok
        Source.FACEBOOK -> facebook
    }

    fun download(source: Source) {
        val ui = stateFor(source)
        if (ui.busy) return

        val context = getApplication<Application>()
        val link = ui.url.trim()
        if (link.isEmpty()) {
            ui.status = context.getString(R.string.error_paste_link)
            return
        }

        ui.busy = true
        ui.progress = 0f
        ui.status = context.getString(R.string.state_fetching)

        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    when (source) {
                        Source.TIKTOK -> VideoFetcher.fetchTikTok(link)
                        Source.FACEBOOK -> VideoFetcher.fetchFacebook(link)
                    }
                }
                ui.status = context.getString(R.string.state_downloading_title, result.title)

                val fileName = Saver.sanitizeFileName(result.title) + "." + result.ext
                val savedAs = withContext(Dispatchers.IO) {
                    Saver.downloadUrl(context, result.url, fileName, result.mime, result.referer) { fraction ->
                        // Só repinta a cada 1%: um vídeo de 50 MB gerava centenas
                        // de escritas de estado, uma por bloco de 64 KB.
                        if (fraction - ui.progress >= 0.01f || fraction >= 1f) {
                            ui.progress = fraction
                        }
                    }
                }
                ui.status = context.getString(R.string.saved_to, savedAs)
                toastChannel.trySend(context.getString(R.string.saved_toast))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui.status = context.getString(
                    R.string.error_generic,
                    e.message ?: context.getString(R.string.error_unknown),
                )
            } finally {
                ui.busy = false
            }
        }
    }
}

/** Status do WhatsApp: pasta autorizada, listagem, miniaturas e gravação. */
class StatusViewModel(application: Application) : AndroidViewModel(application) {

    var tree by mutableStateOf(StatusFinder.savedTree(application))
        private set
    var items by mutableStateOf<List<StatusMedia>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var savedUris by mutableStateOf(emptySet<String>())
        private set

    private val toastChannel = Channel<String>(Channel.BUFFERED)
    val toasts = toastChannel.receiveAsFlow()

    private val thumbnails = ThumbnailCache()

    val initialPickerUri: Uri get() = StatusFinder.initialPickerUri()

    fun onFolderPicked(picked: Uri?) {
        val context = getApplication<Application>()
        if (picked == null) {
            message = context.getString(R.string.folder_denied)
            return
        }
        try {
            StatusFinder.remember(context, picked)
        } catch (e: SecurityException) {
            message = context.getString(
                R.string.error_generic,
                e.message ?: context.getString(R.string.error_unknown),
            )
            return
        }
        tree = picked
        message = if (StatusFinder.looksLikeStatusFolder(picked)) {
            ""
        } else {
            context.getString(R.string.folder_wrong)
        }
        rescan()
    }

    fun rescan() {
        val folder = tree ?: return
        if (scanning) return
        val context = getApplication<Application>()

        scanning = true
        message = context.getString(R.string.scan_searching)
        viewModelScope.launch {
            try {
                val found = withContext(Dispatchers.IO) { StatusFinder.scan(context, folder) }
                items = found
                message = if (found.isEmpty()) {
                    context.getString(R.string.scan_empty)
                } else {
                    context.getString(R.string.scan_found, found.size)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = context.getString(
                    R.string.error_generic,
                    e.message ?: context.getString(R.string.error_unknown),
                )
            } finally {
                scanning = false
            }
        }
    }

    suspend fun thumbnail(media: StatusMedia): Bitmap? =
        thumbnails.load(getApplication(), media)

    fun save(media: StatusMedia) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            try {
                val savedAs = withContext(Dispatchers.IO) {
                    Saver.saveDocument(
                        context,
                        media.uri,
                        Saver.sanitizeFileName(media.name),
                        StatusFinder.mimeFor(media),
                    )
                }
                savedUris = savedUris + media.uri.toString()
                message = context.getString(R.string.saved_to, savedAs)
                toastChannel.trySend(context.getString(R.string.saved_toast))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = context.getString(
                    R.string.error_saving,
                    e.message ?: context.getString(R.string.error_unknown),
                )
                toastChannel.trySend(context.getString(R.string.error_saving_short))
            }
        }
    }

    fun isSaved(media: StatusMedia): Boolean = media.uri.toString() in savedUris

    /**
     * Partilha o status diretamente pelo URI do SAF.
     * Não é preciso FileProvider: temos autorização de leitura persistida e
     * passamo-la adiante com FLAG_GRANT_READ_URI_PERMISSION.
     */
    fun shareIntent(media: StatusMedia): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = StatusFinder.mimeFor(media)
            putExtra(Intent.EXTRA_STREAM, media.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(
            send,
            getApplication<Application>().getString(R.string.share_chooser),
        ).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

/**
 * Miniaturas em cache LRU limitada a 1/8 da memória da app.
 * Antes eram redescodificadas a cada scroll de volta.
 */
private class ThumbnailCache {

    private val cache = object : LruCache<String, Bitmap>(maxSizeKilobytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun load(context: Context, media: StatusMedia): Bitmap? {
        val key = media.uri.toString()
        cache.get(key)?.let { return it }
        val decoded = withContext(Dispatchers.IO) { decode(context, media) } ?: return null
        cache.put(key, decoded)
        return decoded
    }

    private fun decode(context: Context, media: StatusMedia): Bitmap? = try {
        if (media.isVideo) videoFrame(context, media.uri) else imageThumbnail(context, media.uri)
    } catch (e: Exception) {
        null
    }

    private fun videoFrame(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                return context.contentResolver.loadThumbnail(uri, Size(THUMB_PX, THUMB_PX), null)
            }
            // Nem todos os providers geram miniatura; nesse caso extraímos o frame.
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(
                    -1,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    THUMB_PX,
                    THUMB_PX,
                )
            } else {
                retriever.frameAtTime
            }
        } finally {
            retriever.release()
        }
    }

    private fun imageThumbnail(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val smallestSide = minOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = maxOf(1, smallestSide / THUMB_PX)
        }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    private companion object {
        const val THUMB_PX = 320

        fun maxSizeKilobytes(): Int =
            (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt().coerceAtLeast(4 * 1024)
    }
}
