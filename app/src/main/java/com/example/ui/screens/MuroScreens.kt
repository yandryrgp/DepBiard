package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.TipoPublicacion
import com.example.domain.model.Usuario
import java.io.File
import com.example.ui.components.AvatarUsuario
import com.example.ui.components.BadgeCategoria
import com.example.ui.components.ChipEstadoSync
import com.example.ui.components.DateFormatter
import com.example.ui.components.DialogoConfirmacion
import com.example.ui.components.EstadoCarga
import com.example.ui.components.EstadoError
import com.example.ui.components.EstadoVacio
import com.example.ui.components.TarjetaPublicacion
import com.example.ui.theme.DeptBoardThemeTokens
import com.example.ui.viewmodel.CrearPublicacionViewModel
import com.example.ui.viewmodel.DetallePublicacionUiState
import com.example.ui.viewmodel.DetallePublicacionViewModel
import com.example.ui.viewmodel.MuroUiState
import com.example.ui.viewmodel.MuroViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuroScreen(
    usuarioActual: Usuario?,
    onCrearPublicacion: () -> Unit,
    onAbrirDetalle: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MuroViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val categoriaSeleccionada by viewModel.categoriaSeleccionada.collectAsStateWithLifecycle()
    val consulta by viewModel.consultaBusqueda.collectAsStateWithLifecycle()
    val refrescando by viewModel.refrescando.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()
    val extra = DeptBoardThemeTokens.extraColors

    Scaffold(
        modifier = modifier,
        floatingActionButton = {
            if (usuarioActual?.rol?.puedePublicarEnMuro == true) {
                FloatingActionButton(
                    onClick = onCrearPublicacion,
                    containerColor = extra.unreadBadge,
                    contentColor = extra.onUnreadBadge,
                    modifier = Modifier.testTag("muro_fab_crear")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.muro_nueva_publicacion)
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = consulta,
                onValueChange = viewModel::onBusquedaChange,
                placeholder = { Text(stringResource(R.string.muro_buscar_hint)) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (consulta.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onBusquedaChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("muro_search_input")
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                item {
                    FilterChip(
                        selected = categoriaSeleccionada == null,
                        onClick = { viewModel.seleccionarCategoria(null) },
                        label = { Text(stringResource(R.string.muro_todas_categorias)) }
                    )
                }
                items(CategoriaPublicacion.entries) { categoria ->
                    FilterChip(
                        selected = categoriaSeleccionada == categoria,
                        onClick = { viewModel.seleccionarCategoria(categoria) },
                        label = { Text(categoria.etiqueta) }
                    )
                }
            }

            PullToRefreshBox(
                isRefreshing = refrescando,
                onRefresh = viewModel::refrescar,
                modifier = Modifier.fillMaxSize()
            ) {
                when (val estado = uiState) {
                    MuroUiState.Cargando -> EstadoCarga()
                    is MuroUiState.Error -> EstadoError(
                        mensaje = estado.mensaje,
                        onReintentar = viewModel::refrescar
                    )
                    MuroUiState.Vacio -> EstadoVacio(
                        icono = Icons.Filled.Newspaper,
                        titulo = stringResource(R.string.muro_vacio_titulo),
                        subtitulo = stringResource(R.string.muro_vacio_subtitulo)
                    )
                    is MuroUiState.Exito -> {
                        LazyColumn(
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 88.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(estado.publicaciones, key = { it.id }) { publicacion ->
                                TarjetaPublicacion(
                                    publicacion = publicacion,
                                    autor = perfiles[publicacion.autorId],
                                    onClick = { onAbrirDetalle(publicacion.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CrearPublicacionScreen(
    onVolver: () -> Unit,
    onPublicada: (String) -> Unit,
    viewModel: CrearPublicacionViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(state.publicadaId) {
        state.publicadaId?.let { onPublicada(it) }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            val info = obtenerNombreYExtension(context, it, "jpg")
            viewModel.onArchivoSeleccionado(it, info.first, info.second)
        }
    }

    val docPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let {
            val info = obtenerNombreYExtension(context, it, "pdf")
            viewModel.onArchivoSeleccionado(it, info.first, info.second)
        }
    }

    val extra = DeptBoardThemeTokens.extraColors

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = extra.headerBackground,
                    titleContentColor = extra.headerContent,
                    navigationIconContentColor = extra.headerContent
                ),
                title = { Text(stringResource(R.string.crear_pub_titulo)) },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.accion_volver)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.crear_pub_tipo),
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TipoPublicacion.entries) { tipo ->
                        FilterChip(
                            selected = state.tipo == tipo,
                            onClick = { viewModel.onTipoChange(tipo) },
                            label = { Text(tipo.etiqueta) }
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.crear_pub_categoria),
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(CategoriaPublicacion.entries) { cat ->
                        FilterChip(
                            selected = state.categoria == cat,
                            onClick = { viewModel.onCategoriaChange(cat) },
                            label = { Text(cat.etiqueta) }
                        )
                    }
                }

                OutlinedTextField(
                    value = state.titulo,
                    onValueChange = viewModel::onTituloChange,
                    label = { Text(stringResource(R.string.crear_pub_campo_titulo)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crear_pub_titulo_input")
                )

                OutlinedTextField(
                    value = state.texto,
                    onValueChange = viewModel::onTextoChange,
                    label = { Text(stringResource(R.string.crear_pub_campo_texto)) },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("crear_pub_texto_input")
                )

                when (state.tipo) {
                    TipoPublicacion.ENLACE -> {
                        OutlinedTextField(
                            value = state.enlaceUrl,
                            onValueChange = viewModel::onEnlaceChange,
                            label = { Text(stringResource(R.string.crear_pub_campo_enlace)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("crear_pub_enlace_input")
                        )
                    }
                    TipoPublicacion.FOTO -> {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.AttachFile, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                state.nombreArchivo ?: stringResource(R.string.crear_pub_seleccionar_foto)
                            )
                        }
                    }
                    TipoPublicacion.DOCUMENTO -> {
                        OutlinedButton(
                            onClick = {
                                docPicker.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    )
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Description, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                state.nombreArchivo ?: stringResource(R.string.crear_pub_seleccionar_documento)
                            )
                        }
                    }
                    TipoPublicacion.TEXTO -> Unit
                }

                state.progresoSubida?.let { pct ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "${stringResource(R.string.crear_pub_subiendo)} ($pct%)",
                            style = MaterialTheme.typography.bodySmall
                        )
                        LinearProgressIndicator(
                            progress = { pct / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                state.errorMensaje?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(err, modifier = Modifier.padding(12.dp))
                    }
                }

                Button(
                    onClick = viewModel::publicar,
                    enabled = !state.publicando,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("crear_pub_submit_button")
                ) {
                    if (state.publicando) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text(stringResource(R.string.crear_pub_publicar))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetallePublicacionScreen(
    usuarioActual: Usuario?,
    onVolver: () -> Unit,
    viewModel: DetallePublicacionViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()
    val nuevoComentario by viewModel.nuevoComentario.collectAsStateWithLifecycle()
    val enviando by viewModel.enviandoComentario.collectAsStateWithLifecycle()
    val evento by viewModel.eventoMensaje.collectAsStateWithLifecycle()
    val eliminada by viewModel.eliminada.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var mostrarDialogoEliminar by remember { mutableStateOf(false) }
    val context = LocalContext.current

    LaunchedEffect(eliminada) {
        if (eliminada) onVolver()
    }

    LaunchedEffect(evento) {
        evento?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarMensaje()
        }
    }

    val pubActual = (uiState as? DetallePublicacionUiState.Exito)?.publicacion
    val esAdmin = usuarioActual?.rol?.esAdmin == true
    val puedeBorrarPub = pubActual != null &&
        (esAdmin || usuarioActual?.coincideConAutor(pubActual.autorId) == true)

    if (mostrarDialogoEliminar) {
        DialogoConfirmacion(
            titulo = stringResource(R.string.detalle_pub_eliminar_titulo),
            mensaje = stringResource(R.string.detalle_pub_eliminar_mensaje),
            textoConfirmar = stringResource(R.string.accion_eliminar),
            onConfirmar = {
                mostrarDialogoEliminar = false
                viewModel.eliminarPublicacion()
            },
            onCancelar = { mostrarDialogoEliminar = false }
        )
    }

    val extra = DeptBoardThemeTokens.extraColors

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = extra.headerBackground,
                    titleContentColor = extra.headerContent,
                    navigationIconContentColor = extra.headerContent,
                    actionIconContentColor = extra.headerContent
                ),
                title = { Text(stringResource(R.string.detalle_pub_titulo)) },
                navigationIcon = {
                    IconButton(onClick = onVolver) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.accion_volver)
                        )
                    }
                },
                actions = {
                    if (esAdmin && pubActual != null) {
                        IconButton(onClick = { viewModel.alternarDestacada(pubActual.destacada) }) {
                            Icon(
                                imageVector = if (pubActual.destacada) {
                                    Icons.Filled.PushPin
                                } else {
                                    Icons.Outlined.PushPin
                                },
                                contentDescription = stringResource(
                                    if (pubActual.destacada) {
                                        R.string.detalle_pub_quitar_destacada
                                    } else {
                                        R.string.detalle_pub_destacar
                                    }
                                )
                            )
                        }
                    }
                    if (puedeBorrarPub) {
                        IconButton(onClick = { mostrarDialogoEliminar = true }) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.accion_eliminar)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        when (val estado = uiState) {
            DetallePublicacionUiState.Cargando -> EstadoCarga(modifier = Modifier.padding(innerPadding))
            is DetallePublicacionUiState.Error -> EstadoError(
                mensaje = estado.mensaje,
                modifier = Modifier.padding(innerPadding)
            )
            is DetallePublicacionUiState.Exito -> {
                val pub = estado.publicacion
                val autor = perfiles[pub.autorId]
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .imePadding()
                ) {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        item {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BadgeCategoria(pub.categoria)
                                if (pub.destacada) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.tertiary,
                                        contentColor = MaterialTheme.colorScheme.onTertiary,
                                        shape = MaterialTheme.shapes.extraSmall
                                    ) {
                                        Text(
                                            text = stringResource(R.string.badge_destacada),
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                                ChipEstadoSync(pub.syncStatus)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(pub.titulo, style = MaterialTheme.typography.headlineSmall)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AvatarUsuario(
                                    nombre = autor?.nombreParaMostrar ?: "Miembro",
                                    fotoUrl = autor?.fotoUrl,
                                    tamano = 32.dp
                                )
                                Column {
                                    Text(
                                        text = autor?.nombreParaMostrar ?: "Miembro del departamento",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = DateFormatter.formatearFechaHora(pub.fechaMillis),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = pub.texto,
                                style = MaterialTheme.typography.bodyLarge
                            )

                            if (!pub.url.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                when (pub.tipo) {
                                    TipoPublicacion.FOTO -> {
                                        AsyncImage(
                                            model = pub.url,
                                            contentDescription = pub.titulo,
                                            contentScale = ContentScale.FillWidth,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(MaterialTheme.shapes.medium)
                                        )
                                    }
                                    TipoPublicacion.DOCUMENTO, TipoPublicacion.ENLACE -> {
                                        OutlinedButton(
                                            onClick = {
                                                abrirRecursoExterno(context, pub.url)
                                            }
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                stringResource(
                                                    if (pub.tipo == TipoPublicacion.DOCUMENTO) {
                                                        R.string.detalle_pub_abrir_documento
                                                    } else {
                                                        R.string.detalle_pub_abrir_enlace
                                                    }
                                                )
                                            )
                                        }
                                    }
                                    TipoPublicacion.TEXTO -> Unit
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider()
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "${stringResource(R.string.detalle_pub_comentarios)} (${estado.comentarios.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        if (estado.comentarios.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.detalle_pub_sin_comentarios),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            items(estado.comentarios, key = { it.id }) { comentario ->
                                val autorCom = perfiles[comentario.autorId]
                                val puedeBorrarCom = esAdmin || usuarioActual?.coincideConAutor(comentario.autorId) == true
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        AvatarUsuario(
                                            nombre = autorCom?.nombreParaMostrar ?: "M",
                                            fotoUrl = autorCom?.fotoUrl,
                                            tamano = 30.dp
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = autorCom?.nombreParaMostrar ?: "Miembro",
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                                Text(
                                                    text = DateFormatter.formatearFechaHora(comentario.fechaMillis),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                ChipEstadoSync(comentario.syncStatus)
                                            }
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(comentario.texto, style = MaterialTheme.typography.bodyMedium)
                                        }
                                        if (puedeBorrarCom) {
                                            IconButton(onClick = { viewModel.eliminarComentario(comentario.id) }) {
                                                Icon(
                                                    imageVector = Icons.Filled.Delete,
                                                    contentDescription = stringResource(R.string.accion_eliminar),
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = nuevoComentario,
                            onValueChange = viewModel::onComentarioChange,
                            placeholder = { Text(stringResource(R.string.detalle_pub_escribir_comentario)) },
                            maxLines = 3,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = viewModel::enviarComentario,
                            enabled = !enviando && nuevoComentario.isNotBlank(),
                            modifier = Modifier.testTag("enviar_comentario_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.detalle_pub_enviar_comentario)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun obtenerNombreYExtension(
    context: Context,
    uri: Uri,
    extensionDefecto: String
): Pair<String, String> {
    val nombre = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && idx != -1) cursor.getString(idx) else null
            }
    }.getOrNull() ?: "archivo.$extensionDefecto"
    val ext = nombre.substringAfterLast('.', extensionDefecto).lowercase()
    return nombre to ext
}

private fun abrirRecursoExterno(context: Context, url: String) {
    runCatching {
        val parsed = Uri.parse(url)
        val intent = if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
            val file = File(parsed.path!!)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val mime = when (file.extension.lowercase()) {
                "pdf" -> "application/pdf"
                "doc" -> "application/msword"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                else -> "*/*"
            }
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_VIEW, parsed)
        }
        context.startActivity(intent)
    }
}
