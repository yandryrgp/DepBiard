package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.model.RolUsuario
import com.example.domain.model.Usuario
import com.example.ui.components.AvatarUsuario
import com.example.ui.components.BadgeCategoria
import com.example.ui.components.BadgeRol
import com.example.ui.components.ChipEstadoSync
import com.example.ui.components.DateFormatter
import com.example.ui.components.DialogoDiagnosticoSync
import com.example.ui.components.EstadoError
import com.example.ui.theme.DeptBoardThemeTokens
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.PerfilViewModel

@Composable
fun PerfilScreen(
    usuarioActual: Usuario?,
    onIrAAdmin: () -> Unit,
    onCerrarSesion: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PerfilViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
    val logsDiagnostico by viewModel.logsDiagnostico.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var mostrarDialogoPass by remember { mutableStateOf(false) }
    var mostrarDialogoQuitarFoto by remember { mutableStateOf(false) }
    var mostrarDialogoVincular by remember { mutableStateOf(false) }
    var mostrarDialogoDiagnostico by remember { mutableStateOf(false) }

    LaunchedEffect(usuarioActual?.nombreVisible) {
        viewModel.inicializarNombre(usuarioActual?.nombreVisible)
    }

    LaunchedEffect(state.mensajeExito, state.mensajeError) {
        val msg = state.mensajeExito ?: state.mensajeError
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.limpiarMensajes()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val uid = usuarioActual?.uid ?: return@rememberLauncherForActivityResult
        uri?.let { viewModel.subirFotoPerfil(uid, it, usuarioActual.nombreVisible) }
    }

    if (mostrarDialogoQuitarFoto) {
        AlertDialog(
            onDismissRequest = { mostrarDialogoQuitarFoto = false },
            title = { Text("Quitar foto de perfil") },
            text = { Text("Tu perfil volverá a mostrar las iniciales de tu nombre. ¿Continuar?") },
            confirmButton = {
                Button(
                    enabled = !state.cargandoGuardado,
                    onClick = {
                        viewModel.quitarFotoPerfil(usuarioActual?.nombreVisible)
                        mostrarDialogoQuitarFoto = false
                    }
                ) { Text("Quitar foto") }
            },
            dismissButton = {
                TextButton(onClick = { mostrarDialogoQuitarFoto = false }) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    if (mostrarDialogoPass) {
        var actual by remember { mutableStateOf("") }
        var nueva by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { mostrarDialogoPass = false },
            title = { Text(stringResource(R.string.perfil_cambiar_password)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = actual,
                        onValueChange = { actual = it },
                        label = { Text(stringResource(R.string.perfil_password_actual)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = nueva,
                        onValueChange = { nueva = it },
                        label = { Text(stringResource(R.string.perfil_password_nueva)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !state.cambiandoPassword,
                    onClick = {
                        viewModel.cambiarPassword(actual, nueva) {
                            mostrarDialogoPass = false
                        }
                    }
                ) {
                    Text(stringResource(R.string.accion_guardar))
                }
            },
            dismissButton = {
                TextButton(onClick = { mostrarDialogoPass = false }) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    if (mostrarDialogoVincular) {
        var passwordActual by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { if (!state.vinculandoRemoto) mostrarDialogoVincular = false },
            title = { Text(stringResource(R.string.sync_vincular_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.sync_vincular_descripcion),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passwordActual,
                        onValueChange = { passwordActual = it },
                        label = { Text(stringResource(R.string.perfil_password_actual)) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vincular_remoto_password_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !state.vinculandoRemoto && passwordActual.isNotBlank(),
                    onClick = {
                        viewModel.vincularCuentaRemota(passwordActual) {
                            mostrarDialogoVincular = false
                        }
                    },
                    modifier = Modifier.testTag("vincular_remoto_confirm_button")
                ) {
                    if (state.vinculandoRemoto) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(stringResource(R.string.sync_accion_vincular))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.vinculandoRemoto,
                    onClick = { mostrarDialogoVincular = false }
                ) {
                    Text(stringResource(R.string.accion_cancelar))
                }
            }
        )
    }

    if (mostrarDialogoDiagnostico) {
        val configStatus = remember(syncSummary.remoteUid, syncSummary.estaConectado) {
            viewModel.obtenerConfigStatus()
        }
        DialogoDiagnosticoSync(
            configStatus = configStatus,
            syncSummary = syncSummary,
            logs = logsDiagnostico,
            onSincronizar = viewModel::sincronizarAhora,
            onReintentar = viewModel::reintentarFallidos,
            onCerrar = { mostrarDialogoDiagnostico = false }
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AvatarUsuario(
                            nombre = usuarioActual?.nombreParaMostrar ?: "U",
                            fotoUrl = usuarioActual?.fotoUrl,
                            tamano = 92.dp
                        )

                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.perfil_cambiar_foto))
                        }

                        if (!usuarioActual?.fotoUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { mostrarDialogoQuitarFoto = true },
                                enabled = !state.cargandoGuardado && state.progresoFoto == null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Quitar foto de perfil")
                            }
                        }

                        state.progresoFoto?.let { pct ->
                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Text(
                            text = "@${usuarioActual?.username ?: ""}",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        usuarioActual?.let { BadgeRol(rol = it.rol) }

                        OutlinedTextField(
                            value = state.nombreVisibleEditado,
                            onValueChange = viewModel::onNombreVisibleChange,
                            label = { Text(stringResource(R.string.perfil_nombre_visible)) },
                            supportingText = { Text(stringResource(R.string.perfil_nombre_visible_hint)) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("perfil_nombre_visible_input")
                        )

                        Button(
                            onClick = { viewModel.guardarNombreVisible(usuarioActual?.fotoUrl) },
                            enabled = !state.cargandoGuardado,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("perfil_save_button")
                        ) {
                            Text(stringResource(R.string.perfil_guardar))
                        }
                    }
                }

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (syncSummary.cuentaVinculada) {
                                    Icons.Filled.CloudDone
                                } else {
                                    Icons.Filled.CloudOff
                                },
                                contentDescription = null,
                                tint = if (syncSummary.cuentaVinculada) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.sync_titulo_seccion),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (syncSummary.cuentaVinculada) {
                                        stringResource(R.string.sync_cuenta_vinculada)
                                    } else {
                                        stringResource(R.string.sync_cuenta_no_vinculada)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Text(
                            text = "Pendientes: ${syncSummary.pendientesCount + syncSummary.subidasPendientesCount} · " +
                                "En espera: ${syncSummary.esperandoAuthCount} · " +
                                "Fallidos: ${syncSummary.erroresCount}",
                            style = MaterialTheme.typography.bodySmall
                        )

                        syncSummary.ultimoError?.takeIf { it.isNotBlank() }?.let { err ->
                            Text(
                                text = "Último aviso: $err",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (!syncSummary.cuentaVinculada || usuarioActual?.esCuentaRemota != true) {
                            Button(
                                onClick = { mostrarDialogoVincular = true },
                                enabled = !state.vinculandoRemoto,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("perfil_vincular_remoto_button")
                            ) {
                                Icon(Icons.Filled.Link, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.sync_vincular_boton))
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = viewModel::sincronizarAhora,
                                enabled = syncSummary.cuentaVinculada && syncSummary.estaConectado && !syncSummary.sincronizando,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("perfil_sync_ahora_button")
                            ) {
                                Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.sync_ahora))
                            }

                            if (syncSummary.erroresCount > 0 || syncSummary.esperandoAuthCount > 0) {
                                OutlinedButton(
                                    onClick = viewModel::reintentarFallidos,
                                    enabled = syncSummary.estaConectado && !syncSummary.sincronizando,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.accion_reintentar))
                                }
                            }
                        }

                        TextButton(
                            onClick = { mostrarDialogoDiagnostico = true },
                            modifier = Modifier
                                .align(Alignment.End)
                                .testTag("perfil_diagnostico_button")
                        ) {
                            Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.sync_diagnostico_boton))
                        }
                    }
                }

                if (usuarioActual?.rol?.esAdmin == true) {
                    Button(
                        onClick = onIrAAdmin,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("perfil_admin_button")
                    ) {
                        Icon(Icons.Filled.AdminPanelSettings, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.perfil_ir_admin))
                    }
                }

                OutlinedButton(
                    onClick = { mostrarDialogoPass = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.LockReset, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.perfil_cambiar_password))
                }

                OutlinedButton(
                    onClick = { viewModel.cerrarSesion(onCerrarSesion) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("perfil_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.perfil_cerrar_sesion))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    usuarioActual: Usuario?,
    onVolver: () -> Unit,
    viewModel: AdminViewModel = hiltViewModel()
) {
    val usuarios by viewModel.usuarios.collectAsStateWithLifecycle()
    val invitaciones by viewModel.invitaciones.collectAsStateWithLifecycle()
    val publicaciones by viewModel.publicaciones.collectAsStateWithLifecycle()
    val feedback by viewModel.feedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var tabSeleccionada by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(feedback.mensaje) {
        feedback.mensaje?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.limpiarFeedback()
        }
    }

    val extra = DeptBoardThemeTokens.extraColors

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = extra.headerBackground,
                    titleContentColor = extra.headerContent,
                    navigationIconContentColor = extra.headerContent
                ),
                title = { Text(stringResource(R.string.admin_titulo)) },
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
        if (usuarioActual?.rol?.esAdmin != true) {
            EstadoError(
                mensaje = "Acceso restringido exclusivamente a administradores.",
                onReintentar = onVolver,
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = tabSeleccionada) {
                Tab(
                    selected = tabSeleccionada == 0,
                    onClick = { tabSeleccionada = 0 },
                    text = { Text(stringResource(R.string.admin_tab_usuarios)) }
                )
                Tab(
                    selected = tabSeleccionada == 1,
                    onClick = { tabSeleccionada = 1 },
                    text = { Text(stringResource(R.string.admin_tab_invitaciones)) }
                )
                Tab(
                    selected = tabSeleccionada == 2,
                    onClick = { tabSeleccionada = 2 },
                    text = { Text(stringResource(R.string.admin_tab_moderacion)) }
                )
            }

            when (tabSeleccionada) {
                0 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(usuarios, key = { it.uid }) { usr ->
                            var menuRolAbierto by remember { mutableStateOf(false) }
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AvatarUsuario(
                                        nombre = usr.nombreParaMostrar,
                                        fotoUrl = usr.fotoUrl,
                                        tamano = 40.dp
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = usr.nombreParaMostrar,
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                        Text(
                                            text = "@${usr.username}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Box {
                                            OutlinedButton(onClick = { menuRolAbierto = true }) {
                                                Icon(
                                                    Icons.Filled.Shield,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(usr.rol.etiqueta)
                                            }
                                            DropdownMenu(
                                                expanded = menuRolAbierto,
                                                onDismissRequest = { menuRolAbierto = false }
                                            ) {
                                                RolUsuario.entries.forEach { rol ->
                                                    DropdownMenuItem(
                                                        text = { Text(rol.etiqueta) },
                                                        onClick = {
                                                            menuRolAbierto = false
                                                            viewModel.cambiarRol(usr.uid, rol)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Switch(
                                            checked = usr.activo,
                                            onCheckedChange = { viewModel.alternarActivo(usr.uid, usr.activo) }
                                        )
                                        Text(
                                            text = stringResource(
                                                if (usr.activo) R.string.admin_estado_activo
                                                else R.string.admin_estado_inactivo
                                            ),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    var rolParaInv by remember { mutableStateOf(RolUsuario.MIEMBRO) }
                    val copiadoTexto = stringResource(R.string.admin_codigo_copiado)

                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text("Nueva invitación cerrada (Sin caducidad)", style = MaterialTheme.typography.titleMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        RolUsuario.entries.forEach { rol ->
                                            FilterChip(
                                                selected = rolParaInv == rol,
                                                onClick = { rolParaInv = rol },
                                                label = { Text(rol.etiqueta) }
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.generarInvitacion(rolParaInv)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_generate_invite_button")
                                    ) {
                                        Icon(Icons.Filled.Key, contentDescription = null)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.admin_generar_codigo))
                                    }
                                }
                            }
                        }

                        items(invitaciones, key = { it.codigo }) { inv ->
                            val estadoTexto = if (inv.usada) "Usada" else "Disponible"
                            var mostrarQrDialog by remember { mutableStateOf(false) }

                            if (mostrarQrDialog) {
                                AlertDialog(
                                    onDismissRequest = { mostrarQrDialog = false },
                                    title = { Text(stringResource(R.string.admin_qr_titulo)) },
                                    text = {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = stringResource(R.string.admin_qr_instrucciones),
                                                style = MaterialTheme.typography.bodyMedium,
                                                textAlign = TextAlign.Center
                                            )
                                            com.example.ui.components.QrCodeImage(codigo = inv.codigo)
                                            Text(
                                                text = inv.codigo,
                                                style = MaterialTheme.typography.titleLarge
                                            )
                                        }
                                    },
                                    confirmButton = {
                                        Button(onClick = { mostrarQrDialog = false }) {
                                            Text(stringResource(R.string.accion_confirmar))
                                        }
                                    }
                                )
                            }

                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(inv.codigo, style = MaterialTheme.typography.titleMedium)
                                            ChipEstadoSync(syncStatus = inv.syncStatus)
                                        }
                                        Text(
                                            text = "${inv.rolAsignado.etiqueta} · $estadoTexto · Sin caducidad",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { mostrarQrDialog = true }) {
                                        Icon(
                                            Icons.Filled.QrCode,
                                            contentDescription = stringResource(R.string.admin_ver_qr)
                                        )
                                    }
                                    IconButton(onClick = {
                                        clipboard.setText(AnnotatedString(inv.codigo))
                                    }) {
                                        Icon(
                                            Icons.Filled.ContentCopy,
                                            contentDescription = copiadoTexto
                                        )
                                    }
                                    IconButton(onClick = { viewModel.revocarInvitacion(inv.codigo) }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = stringResource(R.string.accion_eliminar)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(publicaciones, key = { it.id }) { pub ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            BadgeCategoria(pub.categoria)
                                            ChipEstadoSync(syncStatus = pub.syncStatus)
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(pub.titulo, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = DateFormatter.formatearFechaHora(pub.fechaMillis),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.eliminarPublicacion(pub.id) }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = stringResource(R.string.accion_eliminar)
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
}
