package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.Constantes
import com.example.domain.model.Chat
import com.example.domain.model.Historia
import com.example.domain.model.PerfilPublico
import com.example.domain.model.TipoHistoria
import com.example.domain.model.Usuario
import com.example.ui.components.AvatarConAnilloHistoria
import com.example.ui.components.AvatarUsuario
import com.example.ui.components.ChipEstadoSync
import com.example.ui.components.DateFormatter
import com.example.ui.components.EstadoCarga
import com.example.ui.components.EstadoError
import com.example.ui.components.EstadoVacio
import com.example.ui.theme.DeptBoardThemeTokens
import com.example.ui.theme.StoryFondoPaletteArgb
import com.example.ui.viewmodel.ComunidadConCanales
import com.example.ui.viewmodel.ComunidadesUiState
import com.example.ui.viewmodel.ComunidadesViewModel
import com.example.ui.viewmodel.HistoriaGrupoAutor
import com.example.ui.viewmodel.HistoriasViewModel
import kotlinx.coroutines.delay

@Composable
fun HistoriasScreen(
    usuarioActual: Usuario?,
    modifier: Modifier = Modifier,
    viewModel: HistoriasViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val extra = DeptBoardThemeTokens.extraColors

    var mostrarCrearTexto by remember { mutableStateOf(false) }
    var uriFotoPendiente by remember { mutableStateOf<Uri?>(null) }
    var grupoEnVisor by remember { mutableStateOf<HistoriaGrupoAutor?>(null) }

    LaunchedEffect(state.mensajeEvento) {
        state.mensajeEvento?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarEvento()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) uriFotoPendiente = uri
    }

    if (mostrarCrearTexto) {
        DialogoHistoriaTexto(
            publicando = state.publicando,
            onPublicar = { texto, colorArgb ->
                viewModel.publicarTexto(texto, colorArgb) { mostrarCrearTexto = false }
            },
            onCancelar = { mostrarCrearTexto = false }
        )
    }

    uriFotoPendiente?.let { uri ->
        DialogoHistoriaFoto(
            imagenUri = uri,
            publicando = state.publicando,
            progresoSubida = state.progresoSubida,
            onPublicar = { pie ->
                viewModel.publicarFoto(uri, pie) { uriFotoPendiente = null }
            },
            onCancelar = { uriFotoPendiente = null }
        )
    }

    grupoEnVisor?.let { grupo ->
        VisorHistoriaOverlay(
            grupo = grupo,
            esAdmin = usuarioActual?.rol?.esAdmin == true,
            onMarcarVista = viewModel::marcarVista,
            onEliminar = { historiaId ->
                viewModel.eliminarHistoria(historiaId)
                if (grupo.historias.size <= 1) {
                    grupoEnVisor = null
                }
            },
            onCerrar = { grupoEnVisor = null }
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = { mostrarCrearTexto = true },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("historias_fab_texto")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.historias_nuevo_texto)
                    )
                }
                FloatingActionButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    containerColor = extra.unreadBadge,
                    contentColor = extra.onUnreadBadge,
                    modifier = Modifier.testTag("historias_fab_foto")
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = stringResource(R.string.historias_nueva_foto)
                    )
                }
            }
        }
    ) { innerPadding ->
        if (state.cargando) {
            EstadoCarga(modifier = Modifier.padding(innerPadding))
            return@Scaffold
        }

        val misHistoriasGrupo = remember(state.misHistorias, usuarioActual) {
            if (state.misHistorias.isEmpty()) null
            else HistoriaGrupoAutor(
                autorId = usuarioActual?.uid.orEmpty(),
                autorNombre = usuarioActual?.nombreParaMostrar ?: "Mi estado",
                autorFotoUrl = usuarioActual?.fotoUrl,
                esPropia = true,
                historias = state.misHistorias,
                tieneNoVistas = false
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 120.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                Text(
                    text = stringResource(R.string.historias_titulo),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }

            item {
                Surface(
                    onClick = {
                        if (misHistoriasGrupo != null) {
                            grupoEnVisor = misHistoriasGrupo
                        } else {
                            mostrarCrearTexto = true
                        }
                    },
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mi_estado_row")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AvatarConAnilloHistoria(
                            nombre = usuarioActual?.nombreParaMostrar ?: "Yo",
                            fotoUrl = usuarioActual?.fotoUrl,
                            totalSegmentos = state.misHistorias.size,
                            tieneNoVistas = state.misHistorias.isNotEmpty(),
                            tamano = 52.dp,
                            mostrarBotonMas = state.misHistorias.isEmpty()
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.historias_mi_estado),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (state.misHistorias.isEmpty()) {
                                    stringResource(R.string.historias_toca_anadir)
                                } else {
                                    "${state.misHistorias.size} publicación(es) · ${
                                        DateFormatter.formatearTiempoRelativo(
                                            state.misHistorias.last().fechaMillis
                                        )
                                    }"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (state.misHistorias.isNotEmpty()) {
                            IconButton(onClick = { mostrarCrearTexto = true }) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = stringResource(R.string.historias_nuevo_texto),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            if (state.recientes.isNotEmpty()) {
                item {
                    SeccionCabeceraWhatsApp(
                        titulo = stringResource(R.string.historias_recientes)
                    )
                }
                items(state.recientes, key = { "rec_${it.autorId}" }) { grupo ->
                    FilaEstadoCompanero(
                        grupo = grupo,
                        onClick = { grupoEnVisor = grupo }
                    )
                }
            }

            if (state.vistas.isNotEmpty()) {
                item {
                    SeccionCabeceraWhatsApp(
                        titulo = stringResource(R.string.historias_vistas)
                    )
                }
                items(state.vistas, key = { "vis_${it.autorId}" }) { grupo ->
                    FilaEstadoCompanero(
                        grupo = grupo,
                        onClick = { grupoEnVisor = grupo }
                    )
                }
            }

            if (state.misHistorias.isEmpty() && state.recientes.isEmpty() && state.vistas.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.historias_vacio),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SeccionCabeceraWhatsApp(titulo: String) {
    Text(
        text = titulo,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun FilaEstadoCompanero(
    grupo: HistoriaGrupoAutor,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("historia_autor_${grupo.autorId}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AvatarConAnilloHistoria(
                nombre = grupo.autorNombre,
                fotoUrl = grupo.autorFotoUrl,
                totalSegmentos = grupo.historias.size,
                tieneNoVistas = grupo.tieneNoVistas,
                tamano = 52.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = grupo.autorNombre,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DateFormatter.formatearTiempoRelativo(grupo.ultimaFechaMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val ultima = grupo.historias.lastOrNull()
            if (ultima != null) {
                ChipEstadoSync(syncStatus = ultima.syncStatus)
            }
        }
    }
}

@Composable
fun DialogoHistoriaTexto(
    publicando: Boolean,
    onPublicar: (String, Long) -> Unit,
    onCancelar: () -> Unit
) {
    var texto by remember { mutableStateOf("") }
    var colorSeleccionado by remember { mutableLongStateOf(StoryFondoPaletteArgb.first()) }

    AlertDialog(
        onDismissRequest = { if (!publicando) onCancelar() },
        title = { Text(stringResource(R.string.historias_nuevo_texto)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(Color(colorSeleccionado))
                        .padding(16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = texto.ifBlank { stringResource(R.string.historias_escribe_algo) },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White.copy(alpha = if (texto.isBlank()) 0.7f else 1f),
                        textAlign = TextAlign.Center
                    )
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(StoryFondoPaletteArgb) { argb ->
                        val seleccionado = colorSeleccionado == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .then(
                                    if (seleccionado) {
                                        Modifier.border(
                                            width = 2.5.dp,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { colorSeleccionado = argb }
                        )
                    }
                }

                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(Constantes.MAX_TEXTO_HISTORIA) },
                    label = { Text(stringResource(R.string.historias_escribe_algo)) },
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("historia_texto_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onPublicar(texto, colorSeleccionado) },
                enabled = !publicando && texto.isNotBlank(),
                modifier = Modifier.testTag("historia_publicar_button")
            ) {
                Text(stringResource(R.string.historias_publicar))
            }
        },
        dismissButton = {
            TextButton(enabled = !publicando, onClick = onCancelar) {
                Text(stringResource(R.string.accion_cancelar))
            }
        }
    )
}

@Composable
fun DialogoHistoriaFoto(
    imagenUri: Uri,
    publicando: Boolean,
    progresoSubida: Int?,
    onPublicar: (String) -> Unit,
    onCancelar: () -> Unit
) {
    var pieFoto by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!publicando) onCancelar() },
        title = { Text(stringResource(R.string.historias_nueva_foto)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AsyncImage(
                    model = imagenUri,
                    contentDescription = stringResource(R.string.historias_nueva_foto),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(MaterialTheme.shapes.medium)
                )
                OutlinedTextField(
                    value = pieFoto,
                    onValueChange = { pieFoto = it.take(Constantes.MAX_TEXTO_HISTORIA) },
                    label = { Text(stringResource(R.string.historias_pie_foto)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                progresoSubida?.let { pct ->
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onPublicar(pieFoto) },
                enabled = !publicando
            ) {
                Text(stringResource(R.string.historias_publicar))
            }
        },
        dismissButton = {
            TextButton(enabled = !publicando, onClick = onCancelar) {
                Text(stringResource(R.string.accion_cancelar))
            }
        }
    )
}

@Composable
fun VisorHistoriaOverlay(
    grupo: HistoriaGrupoAutor,
    esAdmin: Boolean,
    onMarcarVista: (String) -> Unit,
    onEliminar: (String) -> Unit,
    onCerrar: () -> Unit
) {
    if (grupo.historias.isEmpty()) {
        onCerrar()
        return
    }

    var indice by remember(grupo.autorId) { mutableIntStateOf(0) }
    val indiceSeguro = indice.coerceIn(0, grupo.historias.lastIndex)
    val actual = grupo.historias[indiceSeguro]
    var pausado by remember { mutableStateOf(false) }
    var progreso by remember(actual.id) { mutableIntStateOf(0) }

    LaunchedEffect(actual.id) {
        if (!grupo.esPropia) {
            onMarcarVista(actual.id)
        }
    }

    LaunchedEffect(actual.id, pausado) {
        while (progreso < 100) {
            delay(50L)
            if (!pausado) {
                progreso += 1
            }
        }
        if (indiceSeguro < grupo.historias.lastIndex) {
            indice = indiceSeguro + 1
        } else {
            onCerrar()
        }
    }

    Dialog(
        onDismissRequest = onCerrar,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (actual.tipo == TipoHistoria.TEXTO) {
                        Color(actual.colorFondoArgb)
                    } else {
                        Color.Black
                    }
                )
                .pointerInput(indiceSeguro, grupo.historias.size) {
                    detectTapGestures(
                        onPress = {
                            pausado = true
                            tryAwaitRelease()
                            pausado = false
                        },
                        onTap = { offset ->
                            if (offset.x < size.width * 0.32f) {
                                if (indiceSeguro > 0) indice = indiceSeguro - 1
                            } else {
                                if (indiceSeguro < grupo.historias.lastIndex) {
                                    indice = indiceSeguro + 1
                                } else {
                                    onCerrar()
                                }
                            }
                        }
                    )
                }
        ) {
            if (actual.tipo == TipoHistoria.IMAGEN && !actual.imagenUrl.isNullOrBlank()) {
                AsyncImage(
                    model = actual.imagenUrl,
                    contentDescription = actual.texto.ifBlank { "Estado con foto" },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = actual.texto,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // Gradiente superior para legibilidad de barra de progreso y autor
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    grupo.historias.forEachIndexed { idx, _ ->
                        val p = when {
                            idx < indiceSeguro -> 1f
                            idx == indiceSeguro -> progreso / 100f
                            else -> 0f
                        }
                        LinearProgressIndicator(
                            progress = { p },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AvatarUsuario(
                        nombre = grupo.autorNombre,
                        fotoUrl = grupo.autorFotoUrl,
                        tamano = 38.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (grupo.esPropia) "Mi estado" else grupo.autorNombre,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = DateFormatter.formatearTiempoRelativo(actual.fechaMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    ChipEstadoSync(syncStatus = actual.syncStatus)
                    if (grupo.esPropia || esAdmin) {
                        IconButton(onClick = { onEliminar(actual.id) }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.accion_eliminar),
                                tint = Color.White
                            )
                        }
                    }
                    IconButton(onClick = onCerrar) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.accion_volver),
                            tint = Color.White
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))
                        )
                    )
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (actual.tipo == TipoHistoria.IMAGEN && actual.texto.isNotBlank()) {
                    Text(
                        text = actual.texto,
                        style = MaterialTheme.typography.bodyLarge,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    )
                }
                if (grupo.esPropia) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Visibility,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        val vistasOtros = (actual.vistaPorUids.size - 1).coerceAtLeast(0)
                        Text(
                            text = "Visto por $vistasOtros compañero(s)",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ComunidadesScreen(
    usuarioActual: Usuario?,
    onAbrirChat: (chatId: String, chatNombre: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ComunidadesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()
    val creando by viewModel.creando.collectAsStateWithLifecycle()
    val mensajeEvento by viewModel.mensajeEvento.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var mostrarCrearComunidad by remember { mutableStateOf(false) }
    var comunidadParaAgregarGrupo by remember { mutableStateOf<ComunidadConCanales?>(null) }

    LaunchedEffect(mensajeEvento) {
        mensajeEvento?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarEvento()
        }
    }

    if (mostrarCrearComunidad) {
        DialogoCrearComunidad(
            usuarioActual = usuarioActual,
            perfiles = perfiles,
            creando = creando,
            onCrear = { nombre, desc, miembros ->
                viewModel.crearComunidad(nombre, desc, miembros) {
                    mostrarCrearComunidad = false
                }
            },
            onCancelar = { mostrarCrearComunidad = false }
        )
    }

    comunidadParaAgregarGrupo?.let { itemComunidad ->
        DialogoAgregarGrupoComunidad(
            nombreComunidad = itemComunidad.comunidad.nombre,
            usuarioActual = usuarioActual,
            perfiles = perfiles,
            creando = creando,
            onCrear = { nombreGrupo, miembros ->
                viewModel.agregarGrupo(itemComunidad.comunidad.id, nombreGrupo, miembros) { chatId ->
                    comunidadParaAgregarGrupo = null
                    onAbrirChat(chatId, nombreGrupo.trim())
                }
            },
            onCancelar = { comunidadParaAgregarGrupo = null }
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            contentPadding = PaddingValues(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                Card(
                    onClick = { mostrarCrearComunidad = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("nueva_comunidad_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(modifier = Modifier.size(52.dp)) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Groups,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = DeptBoardThemeTokens.extraColors.unreadBadge,
                                contentColor = DeptBoardThemeTokens.extraColors.onUnreadBadge,
                                border = BorderStroke(2.dp, MaterialTheme.colorScheme.surface),
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(22.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.comunidades_nueva),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.comunidades_subtitulo_banner),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            when (val estado = uiState) {
                ComunidadesUiState.Cargando -> {
                    item { EstadoCarga(modifier = Modifier.height(220.dp)) }
                }
                is ComunidadesUiState.Error -> {
                    item { EstadoError(mensaje = estado.mensaje, modifier = Modifier.height(220.dp)) }
                }
                ComunidadesUiState.Vacio -> {
                    item {
                        EstadoVacio(
                            icono = Icons.Filled.Groups,
                            titulo = stringResource(R.string.comunidades_titulo),
                            subtitulo = stringResource(R.string.comunidades_vacio),
                            modifier = Modifier.height(260.dp)
                        )
                    }
                }
                is ComunidadesUiState.Exito -> {
                    items(estado.comunidades, key = { it.comunidad.id }) { itemCom ->
                        TarjetaComunidadWhatsApp(
                            item = itemCom,
                            onAbrirChat = onAbrirChat,
                            onAgregarGrupo = { comunidadParaAgregarGrupo = itemCom }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TarjetaComunidadWhatsApp(
    item: ComunidadConCanales,
    onAbrirChat: (String, String) -> Unit,
    onAgregarGrupo: () -> Unit
) {
    val com = item.comunidad
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag("comunidad_card_${com.id}")
    ) {
        Column(modifier = Modifier.padding(vertical = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Groups,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = com.nombre,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        ChipEstadoSync(syncStatus = com.syncStatus)
                    }
                    if (com.descripcion.isNotBlank()) {
                        Text(
                            text = com.descripcion,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            )

            // Canal de avisos principal de la comunidad
            val avisosNombre = item.canalAvisos?.nombre ?: stringResource(R.string.comunidades_canal_avisos)
            val avisosId = item.canalAvisos?.id ?: com.canalAvisosId
            FilaCanalComunidad(
                titulo = avisosNombre,
                subtitulo = item.canalAvisos?.ultimoMensajeTexto ?: "Canal de avisos de la comunidad",
                horaMillis = item.canalAvisos?.ultimoMensajeMillis ?: 0L,
                esCanalAvisos = true,
                onClick = { onAbrirChat(avisosId, avisosNombre) }
            )

            item.grupos.forEach { grupo ->
                FilaCanalComunidad(
                    titulo = grupo.nombre,
                    subtitulo = grupo.ultimoMensajeTexto ?: "Grupo · ${grupo.miembros.size} participantes",
                    horaMillis = grupo.ultimoMensajeMillis,
                    esCanalAvisos = false,
                    onClick = { onAbrirChat(grupo.id, grupo.nombre) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onAgregarGrupo,
                    modifier = Modifier.testTag("comunidad_add_grupo_${com.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.GroupAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.comunidades_anadir_grupo))
                }
                Text(
                    text = "${com.miembros.size} miembros · ${item.grupos.size + 1} canales",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun FilaCanalComunidad(
    titulo: String,
    subtitulo: String,
    horaMillis: Long,
    esCanalAvisos: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (esCanalAvisos) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                contentColor = if (esCanalAvisos) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSecondaryContainer
                },
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (esCanalAvisos) Icons.Filled.Campaign else Icons.Filled.Groups,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = titulo,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (horaMillis > 0L) {
                        Text(
                            text = DateFormatter.formatearTiempoLista(horaMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = subtitulo,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun DialogoCrearComunidad(
    usuarioActual: Usuario?,
    perfiles: Map<String, PerfilPublico>,
    creando: Boolean,
    onCrear: (String, String, List<String>) -> Unit,
    onCancelar: () -> Unit
) {
    var nombre by remember { mutableStateOf("") }
    var descripcion by remember { mutableStateOf("") }
    val seleccionados = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = { if (!creando) onCancelar() },
        title = { Text(stringResource(R.string.comunidades_crear_titulo)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { nombre = it.take(Constantes.MAX_NOMBRE_COMUNIDAD) },
                    label = { Text(stringResource(R.string.comunidades_campo_nombre)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crear_comunidad_nombre_input")
                )
                OutlinedTextField(
                    value = descripcion,
                    onValueChange = { descripcion = it.take(Constantes.MAX_DESC_COMUNIDAD) },
                    label = { Text(stringResource(R.string.comunidades_campo_desc)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Participantes:", style = MaterialTheme.typography.labelMedium)
                LazyColumn(modifier = Modifier.height(150.dp)) {
                    val otros = perfiles.values
                        .filter { usuarioActual?.coincideConAutor(it.uid) != true }
                        .distinctBy { it.username }
                    items(otros, key = { it.uid }) { perfil ->
                        val marcado = perfil.uid in seleccionados
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = marcado,
                                onCheckedChange = { ok ->
                                    if (ok) seleccionados.add(perfil.uid)
                                    else seleccionados.remove(perfil.uid)
                                }
                            )
                            Text(perfil.nombreParaMostrar)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCrear(nombre, descripcion, seleccionados.toList()) },
                enabled = !creando && nombre.trim().length >= 2,
                modifier = Modifier.testTag("crear_comunidad_confirm_button")
            ) {
                Text(stringResource(R.string.accion_confirmar))
            }
        },
        dismissButton = {
            TextButton(enabled = !creando, onClick = onCancelar) {
                Text(stringResource(R.string.accion_cancelar))
            }
        }
    )
}

@Composable
private fun DialogoAgregarGrupoComunidad(
    nombreComunidad: String,
    usuarioActual: Usuario?,
    perfiles: Map<String, PerfilPublico>,
    creando: Boolean,
    onCrear: (String, List<String>) -> Unit,
    onCancelar: () -> Unit
) {
    var nombreGrupo by remember { mutableStateOf("") }
    val seleccionados = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = { if (!creando) onCancelar() },
        title = { Text("${stringResource(R.string.comunidades_anadir_grupo)} · $nombreComunidad") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nombreGrupo,
                    onValueChange = { nombreGrupo = it.take(80) },
                    label = { Text("Nombre del grupo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Miembros del grupo:", style = MaterialTheme.typography.labelMedium)
                LazyColumn(modifier = Modifier.height(150.dp)) {
                    val otros = perfiles.values
                        .filter { usuarioActual?.coincideConAutor(it.uid) != true }
                        .distinctBy { it.username }
                    items(otros, key = { it.uid }) { perfil ->
                        val marcado = perfil.uid in seleccionados
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Checkbox(
                                checked = marcado,
                                onCheckedChange = { ok ->
                                    if (ok) seleccionados.add(perfil.uid)
                                    else seleccionados.remove(perfil.uid)
                                }
                            )
                            Text(perfil.nombreParaMostrar)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onCrear(nombreGrupo, seleccionados.toList()) },
                enabled = !creando && nombreGrupo.trim().length >= 2
            ) {
                Text(stringResource(R.string.accion_confirmar))
            }
        },
        dismissButton = {
            TextButton(enabled = !creando, onClick = onCancelar) {
                Text(stringResource(R.string.accion_cancelar))
            }
        }
    )
}
