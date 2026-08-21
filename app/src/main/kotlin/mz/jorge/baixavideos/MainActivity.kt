package mz.jorge.baixavideos

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel

private val BackgroundColor = Color(0xFF14141B)
private val SurfaceColor = Color(0xFF1E1E28)
private val TikTokCyan = Color(0xFF00E5FF)
private val FacebookBlue = Color(0xFF5B9BF8)
private val WhatsAppGreen = Color(0xFF25D366)

// Acima disto o conteúdo deixa de ser legível e passa a parecer esticado.
private val CONTENT_MAX_WIDTH = 560.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
    // rememberSaveable: a aba escolhida sobrevive à rotação do ecrã.
    var selectedTab by rememberSaveable { mutableStateOf(0) }

    Column(
        Modifier
            .fillMaxSize()
            .background(BackgroundColor)
            // O fundo pinta de bordo a bordo, o conteúdo recolhe para dentro das
            // barras de sistema. Com targetSdk 35+ o edge-to-edge é obrigatório;
            // o Spacer fixo de 28.dp que aqui estava dava 73 px contra uma barra
            // de estado de 142 px, e o título ficava por baixo dela.
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Text(
            stringResource(R.string.app_name),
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
                stringResource(R.string.tab_whatsapp),
                stringResource(R.string.tab_tiktok),
                stringResource(R.string.tab_facebook),
            )
            tabs.forEachIndexed { index, name ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(name, fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                )
            }
        }
        when (selectedTab) {
            0 -> WhatsAppTab()
            1 -> DownloadTab(
                accent = TikTokCyan,
                hint = stringResource(R.string.hint_tiktok),
                note = stringResource(R.string.note_tiktok),
                source = Source.TIKTOK,
            )
            2 -> DownloadTab(
                accent = FacebookBlue,
                hint = stringResource(R.string.hint_facebook),
                note = stringResource(R.string.note_facebook),
                source = Source.FACEBOOK,
            )
        }
    }
}

@Composable
private fun DownloadTab(accent: Color, hint: String, note: String, source: Source) {
    val context = LocalContext.current
    // O ViewModel é da Activity, por isso o download continua ao mudar de aba.
    val viewModel: DownloadViewModel = viewModel()
    val ui = viewModel.stateFor(source)

    LaunchedEffect(viewModel) {
        viewModel.toasts.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      // Sem limite, num tablet o campo de link esticava por todo o ecrã.
      Column(Modifier.widthIn(max = CONTENT_MAX_WIDTH)) {
        OutlinedTextField(
            value = ui.url,
            onValueChange = { ui.url = it },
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
        Text(note, color = Color.Gray, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))

        Button(
            onClick = { viewModel.download(source) },
            enabled = !ui.busy,
            colors = ButtonDefaults.buttonColors(backgroundColor = accent),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(
                if (ui.busy) {
                    stringResource(R.string.state_downloading)
                } else {
                    stringResource(R.string.action_download)
                },
                color = Color.Black,
                fontWeight = FontWeight.Bold,
            )
        }

        Spacer(Modifier.height(16.dp))
        if (ui.busy) {
            LinearProgressIndicator(
                progress = ui.progress,
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = accent,
                backgroundColor = SurfaceColor,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (ui.status.isNotEmpty()) {
            Text(ui.status, fontSize = 13.sp, color = Color.White)
        }
      }
    }
}

@Composable
private fun WhatsAppTab() {
    val context = LocalContext.current
    val viewModel: StatusViewModel = viewModel()

    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri -> viewModel.onFolderPicked(uri) }

    LaunchedEffect(viewModel) {
        viewModel.toasts.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }

    // Ao voltar ao app depois de ver os status no WhatsApp, atualiza sozinho.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.rescan()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        if (viewModel.tree == null) {
            Text(
                stringResource(R.string.folder_needed),
                color = Color.White,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.folder_picker_hint),
                color = Color.Gray,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { folderPicker.launch(viewModel.initialPickerUri) },
                colors = ButtonDefaults.buttonColors(backgroundColor = WhatsAppGreen),
                modifier = Modifier.fillMaxWidth().widthIn(max = CONTENT_MAX_WIDTH).height(48.dp),
            ) {
                Text(
                    stringResource(R.string.folder_choose),
                    color = Color.Black,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().widthIn(max = CONTENT_MAX_WIDTH),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { viewModel.rescan() },
                    enabled = !viewModel.scanning,
                    colors = ButtonDefaults.buttonColors(backgroundColor = WhatsAppGreen),
                    modifier = Modifier.weight(1f).height(44.dp),
                ) {
                    Text(
                        if (viewModel.scanning) {
                            stringResource(R.string.scan_searching)
                        } else {
                            stringResource(R.string.scan_refresh)
                        },
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                }
                Button(
                    onClick = { folderPicker.launch(viewModel.initialPickerUri) },
                    colors = ButtonDefaults.buttonColors(backgroundColor = SurfaceColor),
                    modifier = Modifier.height(44.dp),
                ) {
                    Text(
                        stringResource(R.string.folder_change),
                        color = Color.White,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (viewModel.message.isNotEmpty()) {
            Text(viewModel.message, fontSize = 12.sp, color = Color.Gray)
        }
        Spacer(Modifier.height(10.dp))

        LazyVerticalGrid(
            // Adaptive e não Fixed(2): num tablet de 10 polegadas duas colunas
            // davam dois cartões enormes. Assim o número de colunas segue a largura.
            columns = GridCells.Adaptive(minSize = 150.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(viewModel.items, key = { it.uri.toString() }) { media ->
                StatusCard(media, viewModel)
            }
        }
    }
}

@Composable
private fun StatusCard(media: StatusMedia, viewModel: StatusViewModel) {
    val context = LocalContext.current
    var thumbnail by remember(media.uri) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }

    LaunchedEffect(media.uri) {
        thumbnail = viewModel.thumbnail(media)?.asImageBitmap()
    }

    val saved = viewModel.isSaved(media)

    Column(
        Modifier.background(SurfaceColor, RoundedCornerShape(10.dp)).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            val bitmap = thumbnail
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = stringResource(
                        if (media.isVideo) R.string.thumb_video else R.string.thumb_image
                    ),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                )
                if (media.isVideo) {
                    Text("\u25B6", fontSize = 24.sp, color = Color.White)
                }
            } else {
                Text(if (media.isVideo) "\uD83C\uDFAC" else "\uD83D\uDDBC", fontSize = 28.sp)
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(
                onClick = { viewModel.save(media) },
                enabled = !saved,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = WhatsAppGreen,
                    disabledBackgroundColor = Color(0xFF1B5E37),
                ),
                modifier = Modifier.weight(1f).height(30.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    if (saved) {
                        stringResource(R.string.card_saved)
                    } else {
                        stringResource(R.string.card_save)
                    },
                    color = if (saved) Color.White else Color.Black,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Button(
                onClick = { context.startActivity(viewModel.shareIntent(media)) },
                colors = ButtonDefaults.buttonColors(backgroundColor = Color(0xFF2B2B3A)),
                modifier = Modifier.width(64.dp).height(30.dp),
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    stringResource(R.string.card_share),
                    color = Color.White,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
