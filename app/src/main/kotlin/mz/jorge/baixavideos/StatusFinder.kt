package mz.jorge.baixavideos

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri

data class StatusMedia(
    val uri: Uri,
    val name: String,
    val isVideo: Boolean,
    val lastModified: Long,
)

/**
 * Encontra os status do WhatsApp através do Storage Access Framework.
 *
 * O utilizador escolhe a pasta `.Statuses` uma única vez; a autorização é
 * persistida e sobrevive a reinícios. Isto substitui MANAGE_EXTERNAL_STORAGE,
 * que a Google Play restringe a gestores de ficheiros e antivírus.
 */
object StatusFinder {

    private const val PREFS = "all_status_saver"
    private const val KEY_TREE = "status_tree_uri"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

    private val videoExtensions = setOf("mp4", "3gp", "mkv", "webm")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")

    /** Onde o WhatsApp guarda os status, do layout mais recente para o mais antigo. */
    private val knownPaths = listOf(
        "Android/media/com.whatsapp/WhatsApp/Media/.Statuses",
        "Android/media/com.whatsapp.w4b/WhatsApp Business/Media/.Statuses",
        "WhatsApp/Media/.Statuses",
        "WhatsApp Business/Media/.Statuses",
    )

    /** A pasta autorizada anteriormente, ou null se nunca foi escolhida ou já expirou. */
    fun savedTree(context: Context): Uri? {
        val stored = prefs(context).getString(KEY_TREE, null)?.toUri() ?: return null
        val stillGranted = context.contentResolver.persistedUriPermissions.any {
            it.uri == stored && it.isReadPermission
        }
        if (!stillGranted) {
            prefs(context).edit { remove(KEY_TREE) }
            return null
        }
        return stored
    }

    /** Guarda a autorização de leitura de forma permanente. */
    fun remember(context: Context, tree: Uri) {
        context.contentResolver.takePersistableUriPermission(
            tree,
            Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
        prefs(context).edit { putString(KEY_TREE, tree.toString()) }
    }

    /** Sugere ao seletor abrir já dentro da pasta dos status, para o utilizador só confirmar. */
    fun initialPickerUri(): Uri = DocumentsContract.buildDocumentUri(
        EXTERNAL_STORAGE_AUTHORITY,
        "primary:" + knownPaths.first(),
    )

    /** Aviso suave: a pasta escolhida tem mesmo o nome dos status? */
    fun looksLikeStatusFolder(tree: Uri): Boolean = runCatching {
        DocumentsContract.getTreeDocumentId(tree)
            .substringAfterLast('/')
            .equals(".Statuses", ignoreCase = true)
    }.getOrDefault(false)

    /**
     * Lista as mídias da pasta autorizada.
     *
     * Consulta o ContentResolver diretamente em vez de usar DocumentFile, que
     * faz uma chamada IPC por cada atributo de cada ficheiro.
     */
    fun scan(context: Context, tree: Uri): List<StatusMedia> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree),
        )
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )

        val found = mutableListOf<StatusMedia>()
        context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val documentId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue

                val extension = name.substringAfterLast('.', "").lowercase()
                val isVideo = mime.startsWith("video/") || extension in videoExtensions
                val isImage = mime.startsWith("image/") || extension in imageExtensions
                if (!isVideo && !isImage) continue

                found += StatusMedia(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, documentId),
                    name = name,
                    isVideo = isVideo,
                    lastModified = cursor.getLong(3),
                )
            }
        }
        return found.sortedByDescending { it.lastModified }
    }

    fun mimeFor(media: StatusMedia): String = if (media.isVideo) "video/mp4" else "image/jpeg"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
