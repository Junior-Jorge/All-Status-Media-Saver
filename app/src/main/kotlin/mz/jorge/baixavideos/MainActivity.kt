package mz.jorge.baixavideos

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Checkbox
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BackgroundColor = Color(0xFF14141B)
private val SurfaceColor = Color(0xFF1E1E28)
private val YouTubeRed = Color(0xFFFF5252)
private val TikTokCyan = Color(0xFF00E5FF)
private val FacebookBlue = Color(0xFF5B9BF8)
private val WhatsAppGreen = Color(0xFF25D366)

private enum class Source { YOUTUBE, TIKTOK, FACEBOOK }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colors = darkColors(
                    primary = Color(0xFF9E7BFF),
                    background = BackgroundColor,
                    surface = SurfaceColor,
                )
            ) {
                AppRoot()
            }
        }
    }
}

@Composable
private fun AppRoot() {
    var selectedTab by remember { mutableStateOf(0) }

    Column(Modifier.fillMaxSize().background(BackgroundColor)) {
        Spacer(Modifier.height(28.dp))
        Text(
            "All Status media- Saver",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        TabRow(
            selectedTabIndex = selectedTab,
            backgroundColor = SurfaceColor,
            contentColor = Color.White,
        ) {
            val tabs = listOf(
                "💬" to "WhatsApp",
                "▶️" to "YouTube",
                "🎵" to "TikTok",
                "📘" to "Facebook",
            )
            tabs.forEachIndexed { index, (icon, name) ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(icon, fontSize = 18.sp)
                            Text(name, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                    },
                )
            }
        }
        when (selectedTab) {
            0 -> WhatsAppTab()
            1 -> DownloadTab(
                accent = YouTubeRed,
                hint = "Cole aqui o link do YouTube",
                note = "Funciona com vídeos e Shorts. Ficheiros vão para Downloads/BaixaVideos.",
                allowAudioOnly = true,
                source = Source.YOUTUBE,
            )
            2 -> DownloadTab(
                accent = TikTokCyan,
                hint = "Cole aqui o link do TikTok",
                note = "Os vídeos do TikTok são baixados SEM marca de água.",
                allowAudioOnly = false,
                source = Source.TIKTOK,
            )
            3 -> DownloadTab(
                accent = FacebookBlue,
                hint = "Cole aqui o link do Facebook",
                note = "Funciona com vídeos e Reels públicos do Facebook.",
                allowAudioOnly = false,
                source = Source.FACEBOOK,
            )
        }
    }
}

@Composable
private fun DownloadTab(
    accent: Color,
    hint: String,
    note: String,
    allowAudioOnly: Boolean,
    source: Source,
) {
    val context = LocalContext.current
    var url by remember { mutableStateOf("") }
    var audioOnly by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var status by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(hint, color = Color.Gray) },
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = Color.White),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                textColor = Color.White,
                cursorColor = accent,
                focusedBorderColor = accent,
                unfocusedBorderColor = Color.Gray,
                backgroundColor = SurfaceColor,
            ),
        )
        Spacer(Modifier.height(6.dp))
        if (allowAudioOnly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = audioOnly, onCheckedChange = { audioOnly = it })
                Text("Baixar só o áudio (M4A)", fontSize = 14.sp, color = Color.White)
            }
        }
        Text(note, color = Color.Gray, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))

        Button(
            onClick = {
                val link = url.trim()
                if (link.isEmpty()) {
                    status = "Cole um link primeiro."
                    return@Button
                }
                busy = true
                progress = 0f
                status = "A obter informações do vídeo..."
                scope.launch(Dispatchers.IO) {
                    try {
                        val result = when (source) {
                            Source.TIKTOK -> VideoFetcher.fetchTikTok(link)
                            Source.FACEBOOK -> VideoFetcher.fetchFacebook(link)
                            Source.YOUTUBE -> VideoFetcher.fetchYouTube(link, audioOnly)
                        }
                        status = "Baixando: ${result.title}"
                        val fileName = Saver.sanitizeFileName(result.title) + "." + result.ext
                        Saver.downloadUrl(context, result.url, fileName, result.mime) { p ->
                            progress = p
                        }
                        status = "✅ Concluído! Salvo em Downloads/BaixaVideos/$fileName"
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "✅ Vídeo salvo em Downloads/BaixaVideos",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    } catch (e: Exception) {
                        status = "❌ Erro: ${e.message ?: "falha desconhecida"}"
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy,
            colors = ButtonDefaults.buttonColors(backgroundColor = accent),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                if (busy) "Baixando..." else "⬇  Baixar",
                color = Color.Black,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(16.dp))
        if (busy) {
            LinearProgressIndicator(
                progress = progress,
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = accent,
                backgroundColor = SurfaceColor,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (status.isNotEmpty()) {
            Text(status, fontSize = 13.sp, color = Color.White)
        }
    }
}

@Composable
private fun WhatsAppTab() {
    val context = LocalContext.current
    var statusList by remember { mutableStateOf<List<StatusMedia>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var hasPermission by remember { mutableStateOf(StatusFinder.hasPermission(context)) }
    val scope = rememberCoroutineScope()

    fun rescan() {
        if (scanning) return
        scanning = true
        message = "Procurando status..."
        scope.launch(Dispatchers.IO) {
            try {
                val found = StatusFinder.scan()
                statusList = found
                message = if (found.isEmpty()) {
                    "Nenhum status encontrado. Abra o WhatsApp, veja os status e toque em Atualizar."
                } else {
                    "${found.size} status encontrados. Toque em Salvar para guardar."
                }
            } catch (e: Exception) {
                message = "❌ Erro: ${e.message}"
            } finally {
                scanning = false
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (!granted) message = "Sem a permissão não é possível ler os status."
    }

    // Procura automaticamente ao abrir a aba (e assim que a permissão for dada)
    LaunchedEffect(hasPermission) {
        if (hasPermission) rescan()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (!hasPermission) {
            Text(
                "Para ler os status do WhatsApp, o app precisa de permissão de acesso aos ficheiros do telefone.",
                color = Color.White,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 30) {
                        try {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + context.packageName),
                                )
                            )
                        } catch (e: Exception) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                        message = "Ative a permissão e volte ao app."
                    } else {
                        permissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                },
                colors = ButtonDefaults.buttonColors(backgroundColor = WhatsAppGreen),
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text("Dar permissão", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { hasPermission = StatusFinder.hasPermission(context) },
                colors = ButtonDefaults.buttonColors(backgroundColor = SurfaceColor),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Já dei a permissão ✓", color = Color.White, fontSize = 13.sp)
            }
        } else {
            Button(
                onClick = { rescan() },
                enabled = !scanning,
                colors = ButtonDefaults.buttonColors(backgroundColor = WhatsAppGreen),
                modifier = Modifier.fillMaxWidth().height(44.dp),
            ) {
                Text(
                    if (scanning) "Procurando..." else "🔄  Atualizar status",
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        if (message.isNotEmpty()) {
            Text(message, fontSize = 12.sp, color = Color.Gray)
        }
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(statusList, key = { it.file.path }) { media ->
                StatusCard(media) { msg -> message = msg }
            }
        }
    }
}

@Composable
private fun StatusCard(media: StatusMedia, onMessage: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var thumbnail by remember(media.file.path) { mutableStateOf<ImageBitmap?>(null) }
    var saving by remember { mutableStateOf(false) }
    var saved by remember(media.file.path) { mutableStateOf(false) }

    LaunchedEffect(media.file.path) {
        thumbnail = withContext(Dispatchers.IO) { loadThumbnail(media) }
    }

    Column(
        Modifier.background(SurfaceColor, RoundedCornerShape(10.dp)).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = thumbnail
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Text(if (media.isVideo) "🎬" else "🖼️", fontSize = 28.sp)
            }
            if (media.isVideo && bitmap != null) {
                Text("▶", fontSize = 24.sp, color = Color.White)
            }
        }
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = {
                saving = true
                scope.launch(Dispatchers.IO) {
                    try {
                        val mime = if (media.isVideo) "video/mp4" else "image/jpeg"
                        Saver.saveLocalFile(context, media.file, mime)
                        saved = true
                        onMessage("✅ Salvo em Downloads/BaixaVideos/${media.file.name}")
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                context,
                                "✅ Salvo em Downloads/BaixaVideos",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } catch (e: Exception) {
                        onMessage("❌ Erro ao salvar: ${e.message}")
                        withContext(Dispatchers.Main) {
                            Toast.makeText(context, "❌ Erro ao salvar", Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        saving = false
                    }
                }
            },
            enabled = !saving && !saved,
            colors = ButtonDefaults.buttonColors(
                backgroundColor = WhatsAppGreen,
                disabledBackgroundColor = if (saved) Color(0xFF1B5E37) else SurfaceColor,
            ),
            modifier = Modifier.fillMaxWidth().height(30.dp),
            contentPadding = PaddingValues(0.dp),
        ) {
            Text(
                when {
                    saving -> "..."
                    saved -> "✓ Salvo"
                    else -> "Salvar"
                },
                color = if (saved) Color.White else Color.Black,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Cria a miniatura (preview) de uma foto ou de um vídeo de status. */
private fun loadThumbnail(media: StatusMedia): ImageBitmap? = try {
    val bitmap = if (media.isVideo) {
        if (Build.VERSION.SDK_INT >= 29) {
            ThumbnailUtils.createVideoThumbnail(media.file, Size(320, 320), null)
        } else {
            @Suppress("DEPRECATION")
            ThumbnailUtils.createVideoThumbnail(media.file.path, MediaStore.Video.Thumbnails.MINI_KIND)
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(media.file.path, bounds)
        val sample = maxOf(1, minOf(bounds.outWidth, bounds.outHeight) / 320)
        BitmapFactory.decodeFile(
            media.file.path,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }
    bitmap?.asImageBitmap()
} catch (e: Exception) {
    null
}
