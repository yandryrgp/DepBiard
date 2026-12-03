package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.Chat
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoChat
import com.example.domain.model.Usuario
import com.example.ui.components.AvatarConAnilloHistoria
import com.example.ui.components.BurbujaWhatsApp
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ChipEstadoSync
import com.example.ui.components.DateFormatter
import com.example.ui.components.EstadoCarga
import com.example.ui.components.EstadoError
import com.example.ui.components.EstadoVacio
import com.example.ui.components.WhatsAppTickIcon
import com.example.ui.theme.DeptBoardThemeTokens
import com.example.ui.viewmodel.ChatListaUiState
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.FiltroChat
import com.example.ui.viewmodel.HistoriaGrupoAutor
import com.example.ui.viewmodel.HistoriasViewModel
import com.example.ui.viewmodel.MensajesUiState

@Composable
fun ChatListScreen(
    usuarioActual: Usuario?,
    onAbrirChat: (chatId: String, chatNombre: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
    historiasViewModel: HistoriasViewModel = hiltViewModel()
) {
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()
    val consulta by viewModel.consultaBusqueda.collectAsStateWithLifecycle()
    val filtro by viewModel.filtroSeleccionado.collectAsStateWithLifecycle()
    val errorMensaje by viewModel.errorMensaje.collectAsStateWithLifecycle()

    val historiasState by historiasViewModel.uiState.collectAsStateWithLifecycle()

    var mostrarCrearEquipo by remember { mutableStateOf(false) }
    var mostrarSelectorEstado by remember { mutableStateOf(false) }
    var mostrarHistoriaTexto by remember { mutableStateOf(false) }
    var uriHistoriaFoto by remember { mutableStateOf<Uri?>(null) }
    var grupoEnVisor by remember { mutableStateOf<HistoriaGrupoAutor?>(null) }
    var chatPendienteEliminar by remember { mutableStateOf<Chat?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(errorMensaje) {
        errorMensaje?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarError()
        }
    }

    LaunchedEffect(historiasState.mensajeEvento) {
        historiasState.mensajeEvento?.let {
            snackbarHostState.showSnackbar(it)
            historiasViewModel.limpiarEvento()
        }
    }

    val storyPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) uriHistoriaFoto = uri
    }

    chatPendienteEliminar?.let { chat ->
        AlertDialog(
            onDismissRequest = { chatPendienteEliminar = null },
            title = { Text(if (chat.tipo == TipoChat.COMUNIDAD) "Eliminar canal" else "Eliminar chat") },
            text = {
                Text("¿Eliminar «${chat.nombre}»? Se eliminarán también sus mensajes. Esta acción no se puede deshacer.")
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.eliminarChat(chat.id)
                    chatPendienteEliminar = null
                }) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { chatPendienteEliminar = null }) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    if (mostrarSelectorEstado) {
        AlertDialog(
            onDismissRequest = { mostrarSelectorEstado = false },
            title = { Text(stringResource(R.string.historias_mi_estado)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        onClick = {
                            mostrarSelectorEstado = false
                            mostrarHistoriaTexto = true
                        },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Text(stringResource(R.string.historias_nuevo_texto))
                        }
                    }
                    Surface(
                        onClick = {
                            mostrarSelectorEstado = false
                            storyPhotoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null)
                            Text(stringResource(R.string.historias_nueva_foto))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { mostrarSelectorEstado = false }) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    if (mostrarHistoriaTexto) {
        DialogoHistoriaTexto(
            publicando = historiasState.publicando,
            onPublicar = { texto, colorArgb ->
                historiasViewModel.publicarTexto(texto, colorArgb) {
                    mostrarHistoriaTexto = false
                }
            },
            onCancelar = { mostrarHistoriaTexto = false }
        )
    }

    uriHistoriaFoto?.let { uri ->
        DialogoHistoriaFoto(
            imagenUri = uri,
            publicando = historiasState.publicando,
            progresoSubida = historiasState.progresoSubida,
            onPublicar = { pie ->
                historiasViewModel.publicarFoto(uri, pie) {
                    uriHistoriaFoto = null
                }
            },
            onCancelar = { uriHistoriaFoto = null }
        )
    }

    grupoEnVisor?.let { grupo ->
        VisorHistoriaOverlay(
            grupo = grupo,
            esAdmin = usuarioActual?.rol?.esAdmin == true,
            onMarcarVista = historiasViewModel::marcarVista,
            onEliminar = { historiaId ->
                historiasViewModel.eliminarHistoria(historiaId)
                if (grupo.historias.size <= 1) {
                    grupoEnVisor = null
                }
            },
            onCerrar = { grupoEnVisor = null }
        )
    }

    if (mostrarCrearEquipo) {
        val miembrosSeleccionados = remember { mutableStateListOf<String>() }
        var nombreEquipo by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { mostrarCrearEquipo = false },
            title = { Text(stringResource(R.string.chat_nuevo_equipo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nombreEquipo,
                        onValueChange = { nombreEquipo = it },
                        label = { Text("Nombre del grupo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Selecciona participantes:", style = MaterialTheme.typography.labelMedium)
                    LazyColumn(modifier = Modifier.height(180.dp)) {
                        val otros = perfiles.values
                            .filter { perfil -> usuarioActual?.coincideConAutor(perfil.uid) != true }
                            .distinctBy { it.username }
                        items(otros, key = { it.uid }) { perfil ->
                            val marcado = perfil.uid in miembrosSeleccionados
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Checkbox(
                                    checked = marcado,
                                    onCheckedChange = { checked ->
                                        if (checked) miembrosSeleccionados.add(perfil.uid)
                                        else miembrosSeleccionados.remove(perfil.uid)
                                    }
                                )
                                Text(perfil.nombreParaMostrar)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.crearChatEquipo(nombreEquipo, miembrosSeleccionados.toList()) { nuevoId ->
                        mostrarCrearEquipo = false
                        onAbrirChat(nuevoId, nombreEquipo.trim())
                    }
                }) {
                    Text(stringResource(R.string.accion_confirmar))
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarCrearEquipo = false }) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    val extra = DeptBoardThemeTokens.extraColors

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { mostrarCrearEquipo = true },
                containerColor = extra.unreadBadge,
                contentColor = extra.onUnreadBadge,
                modifier = Modifier.testTag("chat_nuevo_equipo_fab")
            ) {
                Icon(
                    imageVector = Icons.Filled.AddComment,
                    contentDescription = stringResource(R.string.chat_nuevo_equipo)
                )
            }
        }
    ) { innerPadding ->
        when (val estado = chatsState) {
            ChatListaUiState.Cargando -> EstadoCarga(modifier = Modifier.padding(innerPadding))
            is ChatListaUiState.Error -> EstadoError(
                mensaje = estado.mensaje,
                modifier = Modifier.padding(innerPadding)
            )
            ChatListaUiState.Vacio -> EstadoVacio(
                icono = Icons.Filled.Forum,
                titulo = stringResource(R.string.chat_titulo),
                subtitulo = stringResource(R.string.chat_lista_vacia),
                modifier = Modifier.padding(innerPadding)
            )
            is ChatListaUiState.Exito -> {
                val misHistoriasGrupo = remember(historiasState.misHistorias, usuarioActual) {
                    if (historiasState.misHistorias.isEmpty()) null
                    else HistoriaGrupoAutor(
                        autorId = usuarioActual?.uid.orEmpty(),
                        autorNombre = usuarioActual?.nombreParaMostrar ?: "Mi estado",
                        autorFotoUrl = usuarioActual?.fotoUrl,
                        esPropia = true,
                        historias = historiasState.misHistorias,
                        tieneNoVistas = false
                    )
                }

                LazyColumn(
                    contentPadding = PaddingValues(bottom = 88.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    item(key = "whatsapp_search_bar") {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            TextField(
                                value = consulta,
                                onValueChange = viewModel::onBusquedaChange,
                                placeholder = {
                                    Text(
                                        text = stringResource(R.string.chat_buscar_hint),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                trailingIcon = {
                                    if (consulta.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.onBusquedaChange("") }) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Limpiar búsqueda"
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("chat_search_input")
                            )
                        }
                    }

                    item(key = "whatsapp_filter_chips") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(bottom = 8.dp)
                        ) {
                            items(FiltroChat.entries) { opcion ->
                                val etiqueta = when (opcion) {
                                    FiltroChat.TODOS -> stringResource(R.string.chat_filtro_todos)
                                    FiltroChat.GENERAL -> stringResource(R.string.chat_filtro_general)
                                    FiltroChat.EQUIPOS -> stringResource(R.string.chat_filtro_equipos)
                                    FiltroChat.COMUNIDADES -> stringResource(R.string.chat_filtro_comunidad)
                                }
                                val seleccionado = filtro == opcion
                                FilterChip(
                                    selected = seleccionado,
                                    onClick = { viewModel.seleccionarFiltro(opcion) },
                                    label = { Text(etiqueta) },
                                    shape = RoundedCornerShape(20.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                )
                            }
                        }
                    }

                    if (consulta.isBlank()) {
                        item(key = "whatsapp_stories_strip") {
                            Column {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    item(key = "strip_mi_estado") {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(66.dp)
                                                .clickable {
                                                    if (misHistoriasGrupo != null) {
                                                        grupoEnVisor = misHistoriasGrupo
                                                    } else {
                                                        mostrarSelectorEstado = true
                                                    }
                                                }
                                        ) {
                                            AvatarConAnilloHistoria(
                                                nombre = usuarioActual?.nombreParaMostrar ?: "Yo",
                                                fotoUrl = usuarioActual?.fotoUrl,
                                                totalSegmentos = historiasState.misHistorias.size,
                                                tieneNoVistas = historiasState.misHistorias.isNotEmpty(),
                                                tamano = 50.dp,
                                                mostrarBotonMas = historiasState.misHistorias.isEmpty()
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = stringResource(R.string.historias_mi_estado),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    val todosOtros = historiasState.recientes + historiasState.vistas
                                    items(todosOtros, key = { "strip_${it.autorId}" }) { grupo ->
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier
                                                .width(66.dp)
                                                .clickable { grupoEnVisor = grupo }
                                        ) {
                                            AvatarConAnilloHistoria(
                                                nombre = grupo.autorNombre,
                                                fotoUrl = grupo.autorFotoUrl,
                                                totalSegmentos = grupo.historias.size,
                                                tieneNoVistas = grupo.tieneNoVistas,
                                                tamano = 50.dp
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = grupo.autorNombre.removePrefix("@"),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                )
                            }
                        }
                    }

                    if (estado.chats.isEmpty()) {
                        item(key = "chats_filtro_vacio") {
                            EstadoVacio(
                                icono = Icons.Filled.Search,
                                titulo = stringResource(R.string.chat_titulo),
                                subtitulo = "No hay conversaciones que coincidan con tu filtro.",
                                modifier = Modifier.height(240.dp)
                            )
                        }
                    } else {
                        items(estado.chats, key = { it.id }) { chat ->
                            FilaChatWhatsApp(
                                chat = chat,
                                usuarioActual = usuarioActual,
                                perfiles = perfiles,
                                onClick = { onAbrirChat(chat.id, chat.nombre) },
                                onEliminar = { chatPendienteEliminar = chat }
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 78.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilaChatWhatsApp(
    chat: Chat,
    usuarioActual: Usuario?,
    perfiles: Map<String, com.example.domain.model.PerfilPublico>,
    onClick: () -> Unit,
    onEliminar: () -> Unit
) {
    val puedeEliminar = chat.tipo != TipoChat.GENERAL &&
        chat.creadorId?.let { usuarioActual?.coincideConAutor(it) == true } == true
    val icono = when (chat.tipo) {
        TipoChat.GENERAL -> Icons.Filled.Forum
        TipoChat.COMUNIDAD -> Icons.Filled.Campaign
        TipoChat.EQUIPO -> Icons.Filled.Groups
    }
    val fondoIcono = when (chat.tipo) {
        TipoChat.GENERAL -> MaterialTheme.colorScheme.primaryContainer
        TipoChat.COMUNIDAD -> MaterialTheme.colorScheme.tertiaryContainer
        TipoChat.EQUIPO -> MaterialTheme.colorScheme.secondaryContainer
    }
    val colorIcono = when (chat.tipo) {
        TipoChat.GENERAL -> MaterialTheme.colorScheme.onPrimaryContainer
        TipoChat.COMUNIDAD -> MaterialTheme.colorScheme.onTertiaryContainer
        TipoChat.EQUIPO -> MaterialTheme.colorScheme.onSecondaryContainer
    }
    val ultimoEsMio = chat.ultimoMensajeAutorId?.let { usuarioActual?.coincideConAutor(it) == true } == true
    val autorUltimo = chat.ultimoMensajeAutorId?.let { perfiles[it]?.nombreParaMostrar }
    val previewBase = chat.ultimoMensajeTexto?.takeIf { it.isNotBlank() }
        ?: when (chat.tipo) {
            TipoChat.GENERAL -> "Canal abierto del departamento"
            TipoChat.COMUNIDAD -> "Canal de avisos de comunidad"
            TipoChat.EQUIPO -> "Grupo · ${chat.miembros.size} miembros"
        }
    val previewTexto = if (
        !chat.ultimoMensajeTexto.isNullOrBlank() &&
        !ultimoEsMio &&
        !autorUltimo.isNullOrBlank()
    ) {
        "$autorUltimo: $previewBase"
    } else {
        previewBase
    }

    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("chat_item_${chat.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = if (chat.tipo == TipoChat.COMUNIDAD) RoundedCornerShape(14.dp) else CircleShape,
                color = fondoIcono,
                contentColor = colorIcono,
                modifier = Modifier.size(50.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icono,
                        contentDescription = null,
                        modifier = Modifier.size(25.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = chat.nombre,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    if (chat.ultimoMensajeMillis > 0L) {
                        Text(
                            text = DateFormatter.formatearTiempoLista(chat.ultimoMensajeMillis),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (ultimoEsMio && !chat.ultimoMensajeTexto.isNullOrBlank()) {
                        WhatsAppTickIcon(syncStatus = chat.syncStatus, tamano = 14.dp)
                    }
                    Text(
                        text = previewTexto,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (chat.syncStatus != SyncStatus.SINCRONIZADO) {
                        ChipEstadoSync(syncStatus = chat.syncStatus)
                    }
                    if (puedeEliminar) {
                        IconButton(
                            onClick = onEliminar,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Eliminar chat o canal",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatDetailScreen(
    chatId: String,
    chatNombre: String,
    usuarioActual: Usuario?,
    onVolver: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val mensajesState by viewModel.mensajesState.collectAsStateWithLifecycle()
    val chatActivo by viewModel.chatActivo.collectAsStateWithLifecycle()
    val texto by viewModel.textoMensaje.collectAsStateWithLifecycle()
    val progresoImagen by viewModel.progresoImagen.collectAsStateWithLifecycle()
    val errorMensaje by viewModel.errorMensaje.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val extra = DeptBoardThemeTokens.extraColors
    val esCreadorChat = chatActivo?.creadorId
        ?.let { usuarioActual?.coincideConAutor(it) == true } == true

    LaunchedEffect(chatId) {
        viewModel.abrirChat(chatId)
    }

    LaunchedEffect(errorMensaje) {
        errorMensaje?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarError()
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { viewModel.enviarImagen(chatId, it) }
    }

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
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = extra.headerContent.copy(alpha = 0.18f),
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Forum,
                                    contentDescription = null,
                                    tint = extra.headerContent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = chatNombre,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "DeptBoard · Canal interno",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.headerContent.copy(alpha = 0.85f)
                            )
                        }
                    }
                },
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
        ChatWallpaperBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                when (val estado = mensajesState) {
                    MensajesUiState.Cargando -> EstadoCarga(modifier = Modifier.weight(1f))
                    is MensajesUiState.Error -> EstadoError(
                        mensaje = estado.mensaje,
                        modifier = Modifier.weight(1f)
                    )
                    MensajesUiState.Vacio -> EstadoVacio(
                        icono = Icons.AutoMirrored.Filled.Chat,
                        titulo = chatNombre,
                        subtitulo = stringResource(R.string.chat_mensajes_vacio),
                        modifier = Modifier.weight(1f)
                    )
                    is MensajesUiState.Exito -> {
                        val agrupados = remember(estado.mensajes) {
                            estado.mensajes
                                .sortedWith(compareBy({ it.fechaMillis }, { it.id }))
                                .groupBy { DateFormatter.formatearDiaGrupo(it.fechaMillis) }
                        }
                        LaunchedEffect(estado.mensajes.size) {
                            if (estado.mensajes.isNotEmpty()) {
                                listState.animateScrollToItem(
                                    maxOf(0, estado.mensajes.size + agrupados.size - 1)
                                )
                            }
                        }

                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            agrupados.forEach { (dia, mensajesDia) ->
                                item(key = "header_$dia") {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 6.dp),
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                            border = BorderStroke(
                                                0.5.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                            ),
                                            shadowElevation = 1.dp
                                        ) {
                                            Text(
                                                text = dia,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                }
                                items(mensajesDia, key = { it.id }) { mensaje ->
                                    val esMio = usuarioActual?.coincideConAutor(mensaje.autorId) == true
                                    val esAdmin = usuarioActual?.rol?.esAdmin == true
                                    val autor = perfiles[mensaje.autorId]
                                    BurbujaWhatsApp(
                                        mensaje = mensaje,
                                        nombreAutor = autor?.nombreParaMostrar ?: "Miembro",
                                        fotoAutor = autor?.fotoUrl,
                                        esMio = esMio,
                                        puedeEliminar = esMio || esAdmin || esCreadorChat,
                                        onEliminar = { viewModel.eliminarMensaje(chatId, mensaje.id) }
                                    )
                                }
                            }
                        }
                    }
                }

                progresoImagen?.let { pct ->
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 2.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 6.dp, end = 4.dp)
                        ) {
                            TextField(
                                value = texto,
                                onValueChange = viewModel::onTextoMensajeChange,
                                placeholder = { Text(stringResource(R.string.chat_escribir_mensaje)) },
                                maxLines = 4,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("chat_message_input")
                            )
                            IconButton(
                                onClick = {
                                    imagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.testTag("chat_adjuntar_imagen_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Image,
                                    contentDescription = stringResource(R.string.chat_adjuntar_imagen),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (texto.isNotBlank()) extra.unreadBadge else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (texto.isNotBlank()) extra.onUnreadBadge else MaterialTheme.colorScheme.onSurfaceVariant,
                        shadowElevation = 2.dp,
                        modifier = Modifier.size(48.dp)
                    ) {
                        IconButton(
                            onClick = { viewModel.enviarTexto(chatId) },
                            enabled = texto.isNotBlank(),
                            modifier = Modifier.testTag("chat_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.chat_enviar)
                            )
                        }
                    }
                }
            }
        }
    }
}
