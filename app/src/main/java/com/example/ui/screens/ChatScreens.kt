package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.MensajeChat
import com.example.domain.model.TipoChat
import com.example.domain.model.TipoMensaje
import com.example.domain.model.Usuario
import com.example.ui.components.AvatarUsuario
import com.example.ui.components.DateFormatter
import com.example.ui.components.EstadoCarga
import com.example.ui.components.EstadoError
import com.example.ui.components.EstadoVacio
import com.example.ui.viewmodel.ChatListaUiState
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.MensajesUiState

@Composable
fun ChatListScreen(
    usuarioActual: Usuario?,
    onAbrirChat: (chatId: String, chatNombre: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val chatsState by viewModel.chatsState.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()
    val errorMensaje by viewModel.errorMensaje.collectAsStateWithLifecycle()

    var mostrarCrearEquipo by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(errorMensaje) {
        errorMensaje?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarError()
        }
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
                        val otros = perfiles.values.filter { it.uid != usuarioActual?.uid }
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

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { mostrarCrearEquipo = true },
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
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
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    items(estado.chats, key = { it.id }) { chat ->
                        Card(
                            onClick = { onAbrirChat(chat.id, chat.nombre) },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_item_${chat.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (chat.tipo == TipoChat.GENERAL) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    modifier = Modifier.size(46.dp)
                                ) {
                                    Icon(
                                        imageVector = if (chat.tipo == TipoChat.GENERAL) {
                                            Icons.Filled.Forum
                                        } else {
                                            Icons.Filled.Groups
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = chat.nombre,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (chat.tipo == TipoChat.GENERAL) {
                                            "Canal abierto del departamento"
                                        } else {
                                            "Grupo · ${chat.miembros.size} miembros"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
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
fun ChatDetailScreen(
    chatId: String,
    chatNombre: String,
    usuarioActual: Usuario?,
    onVolver: () -> Unit,
    viewModel: ChatViewModel = hiltViewModel()
) {
    val mensajesState by viewModel.mensajesState.collectAsStateWithLifecycle()
    val texto by viewModel.textoMensaje.collectAsStateWithLifecycle()
    val progresoImagen by viewModel.progresoImagen.collectAsStateWithLifecycle()
    val errorMensaje by viewModel.errorMensaje.collectAsStateWithLifecycle()
    val perfiles by viewModel.perfiles.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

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
                title = { Text(chatNombre) },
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
        ) {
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
                        estado.mensajes.groupBy { DateFormatter.formatearDiaGrupo(it.fechaMillis) }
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
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                        shape = MaterialTheme.shapes.large,
                                        color = MaterialTheme.colorScheme.surfaceVariant
                                    ) {
                                        Text(
                                            text = dia,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                            items(mensajesDia, key = { it.id }) { mensaje ->
                                val esMio = mensaje.autorId == usuarioActual?.uid
                                val esAdmin = usuarioActual?.rol?.esAdmin == true
                                val autor = perfiles[mensaje.autorId]
                                BurbujaMensaje(
                                    mensaje = mensaje,
                                    nombreAutor = autor?.nombreParaMostrar ?: "Miembro",
                                    fotoAutor = autor?.fotoUrl,
                                    esMio = esMio,
                                    puedeEliminar = esMio || esAdmin,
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

            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
                        contentDescription = stringResource(R.string.chat_adjuntar_imagen)
                    )
                }
                OutlinedTextField(
                    value = texto,
                    onValueChange = viewModel::onTextoMensajeChange,
                    placeholder = { Text(stringResource(R.string.chat_escribir_mensaje)) },
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_message_input")
                )
                Spacer(modifier = Modifier.width(6.dp))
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

@Composable
private fun BurbujaMensaje(
    mensaje: MensajeChat,
    nombreAutor: String,
    fotoAutor: String?,
    esMio: Boolean,
    puedeEliminar: Boolean,
    onEliminar: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (esMio) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!esMio) {
            AvatarUsuario(nombre = nombreAutor, fotoUrl = fotoAutor, tamano = 30.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = if (esMio) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
            tonalElevation = 1.dp,
            modifier = Modifier.widthIn(max = 300.dp)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (!esMio) {
                        Text(
                            text = nombreAutor,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }
                    if (puedeEliminar) {
                        IconButton(
                            onClick = onEliminar,
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.accion_eliminar),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                if (mensaje.tipo == TipoMensaje.IMAGEN && !mensaje.url.isNullOrBlank()) {
                    AsyncImage(
                        model = mensaje.url,
                        contentDescription = "Imagen compartida en el chat",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(MaterialTheme.shapes.small)
                    )
                    if (mensaje.texto.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                if (mensaje.texto.isNotBlank()) {
                    Text(
                        text = mensaje.texto,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = DateFormatter.formatearHora(mensaje.fechaMillis),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}
