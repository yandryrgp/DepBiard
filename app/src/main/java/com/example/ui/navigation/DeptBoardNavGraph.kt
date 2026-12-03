package com.example.ui.navigation

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.DonutLarge
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.domain.model.SupabaseConfigStatus
import com.example.domain.model.SyncDiagnosticEntry
import com.example.domain.model.SyncStateSummary
import com.example.domain.model.Usuario
import com.example.ui.components.BannerEstadoSincronizacion
import com.example.ui.components.BannerSinConexion
import com.example.ui.components.DialogoDiagnosticoSync
import com.example.ui.screens.AdminScreen
import com.example.ui.screens.ChatDetailScreen
import com.example.ui.screens.ChatListScreen
import com.example.ui.screens.ComunidadesScreen
import com.example.ui.screens.CrearPublicacionScreen
import com.example.ui.screens.DetallePublicacionScreen
import com.example.ui.screens.HistoriasScreen
import com.example.ui.screens.LoginScreen
import com.example.ui.screens.MuroScreen
import com.example.ui.screens.PerfilScreen
import com.example.ui.screens.RegistroScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.DeptBoardThemeTokens
import com.example.ui.viewmodel.SessionViewModel
import kotlinx.serialization.Serializable

@Serializable object RutaSplash
@Serializable data class RutaLogin(val aviso: String? = null)
@Serializable object RutaRegistro
@Serializable object RutaHome
@Serializable object RutaCrearPublicacion
@Serializable data class RutaDetallePublicacion(val publicacionId: String)
@Serializable data class RutaChatDetalle(val chatId: String, val chatNombre: String)
@Serializable object RutaAdmin

@Composable
fun DeptBoardNavGraph(
    sessionViewModel: SessionViewModel = hiltViewModel()
) {
    val navController = rememberNavController()
    val usuarioActual by sessionViewModel.usuarioActual.collectAsStateWithLifecycle()
    val estaConectado by sessionViewModel.estaConectado.collectAsStateWithLifecycle()
    val syncSummary by sessionViewModel.syncSummary.collectAsStateWithLifecycle()
    val logsDiagnostico by sessionViewModel.logsDiagnostico.collectAsStateWithLifecycle()
    val avisoDesactivacion by sessionViewModel.avisoDesactivacion.collectAsStateWithLifecycle()

    LaunchedEffect(avisoDesactivacion) {
        avisoDesactivacion?.let { msg ->
            navController.navigate(RutaLogin(aviso = msg)) {
                popUpTo(0) { inclusive = true }
            }
            sessionViewModel.limpiarAvisoDesactivacion()
        }
    }

    NavHost(
        navController = navController,
        startDestination = RutaSplash
    ) {
        composable<RutaSplash> {
            SplashScreen(
                onIrALogin = { aviso ->
                    navController.navigate(RutaLogin(aviso)) {
                        popUpTo<RutaSplash> { inclusive = true }
                    }
                },
                onIrAHome = {
                    navController.navigate(RutaHome) {
                        popUpTo<RutaSplash> { inclusive = true }
                    }
                }
            )
        }

        composable<RutaLogin> { entry ->
            val ruta = entry.toRoute<RutaLogin>()
            LoginScreen(
                estaConectado = estaConectado,
                avisoInicial = ruta.aviso,
                onLoginExitoso = {
                    navController.navigate(RutaHome) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onIrARegistro = {
                    navController.navigate(RutaRegistro)
                }
            )
        }

        composable<RutaRegistro> {
            RegistroScreen(
                estaConectado = estaConectado,
                onRegistroExitoso = {
                    navController.navigate(RutaHome) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onVolverALogin = {
                    navController.popBackStack()
                }
            )
        }

        composable<RutaHome> {
            HomeScaffold(
                usuarioActual = usuarioActual,
                estaConectado = estaConectado,
                syncSummary = syncSummary,
                logsDiagnostico = logsDiagnostico,
                obtenerConfigStatus = sessionViewModel::obtenerConfigStatus,
                onSincronizarAhora = sessionViewModel::sincronizarAhora,
                onReintentarFallidos = sessionViewModel::reintentarFallidos,
                onCrearPublicacion = { navController.navigate(RutaCrearPublicacion) },
                onAbrirDetalle = { id -> navController.navigate(RutaDetallePublicacion(id)) },
                onAbrirChat = { id, nombre -> navController.navigate(RutaChatDetalle(id, nombre)) },
                onIrAAdmin = { navController.navigate(RutaAdmin) },
                onCerrarSesion = {
                    navController.navigate(RutaLogin()) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }

        composable<RutaCrearPublicacion> {
            CrearPublicacionScreen(
                onVolver = { navController.popBackStack() },
                onPublicada = { id ->
                    navController.popBackStack()
                    navController.navigate(RutaDetallePublicacion(id))
                }
            )
        }

        composable<RutaDetallePublicacion> {
            DetallePublicacionScreen(
                usuarioActual = usuarioActual,
                onVolver = { navController.popBackStack() }
            )
        }

        composable<RutaChatDetalle> { entry ->
            val ruta = entry.toRoute<RutaChatDetalle>()
            ChatDetailScreen(
                chatId = ruta.chatId,
                chatNombre = ruta.chatNombre,
                usuarioActual = usuarioActual,
                onVolver = { navController.popBackStack() }
            )
        }

        composable<RutaAdmin> {
            AdminScreen(
                usuarioActual = usuarioActual,
                onVolver = { navController.popBackStack() }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScaffold(
    usuarioActual: Usuario?,
    estaConectado: Boolean,
    syncSummary: SyncStateSummary,
    logsDiagnostico: List<SyncDiagnosticEntry>,
    obtenerConfigStatus: () -> SupabaseConfigStatus,
    onSincronizarAhora: () -> Unit,
    onReintentarFallidos: () -> Unit,
    onCrearPublicacion: () -> Unit,
    onAbrirDetalle: (String) -> Unit,
    onAbrirChat: (String, String) -> Unit,
    onIrAAdmin: () -> Unit,
    onCerrarSesion: () -> Unit
) {
    var pestanaActual by rememberSaveable { mutableIntStateOf(0) }
    var mostrarDiagnosticoSync by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val extra = DeptBoardThemeTokens.extraColors

    if (mostrarDiagnosticoSync) {
        val configStatus = remember(syncSummary.remoteUid, syncSummary.estaConectado) {
            obtenerConfigStatus()
        }
        DialogoDiagnosticoSync(
            configStatus = configStatus,
            syncSummary = syncSummary,
            logs = logsDiagnostico,
            onSincronizar = onSincronizarAhora,
            onReintentar = onReintentarFallidos,
            onCerrar = { mostrarDiagnosticoSync = false }
        )
    }

    var mostrarBannerNotif by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
        )
    }

    val launcherNotif = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        mostrarBannerNotif = false
    }

    val tituloBarra = when (pestanaActual) {
        0 -> stringResource(R.string.app_name)
        1 -> stringResource(R.string.historias_titulo)
        2 -> stringResource(R.string.comunidades_titulo)
        3 -> stringResource(R.string.muro_titulo)
        else -> stringResource(R.string.perfil_titulo)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val esPantallaAncha = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = extra.headerBackground,
                        titleContentColor = extra.headerContent,
                        actionIconContentColor = extra.headerContent
                    ),
                    title = {
                        Text(
                            text = tituloBarra,
                            fontWeight = if (pestanaActual == 0) FontWeight.Bold else FontWeight.SemiBold
                        )
                    },
                    actions = {
                        IconButton(
                            onClick = { mostrarDiagnosticoSync = true },
                            modifier = Modifier.testTag("topbar_sync_button")
                        ) {
                            val tieneErrorEsquema = syncSummary.ultimoError?.let {
                                it.contains("permission denied") || it.contains("RLS") || it.contains("schema.sql")
                            } == true
                            Icon(
                                imageVector = when {
                                    tieneErrorEsquema -> Icons.Filled.CloudOff
                                    syncSummary.sincronizando -> Icons.Filled.Sync
                                    syncSummary.cuentaVinculada -> Icons.Filled.Cloud
                                    else -> Icons.Filled.CloudQueue
                                },
                                tint = if (tieneErrorEsquema) MaterialTheme.colorScheme.error else extra.headerContent,
                                contentDescription = "Diagnóstico de sincronización"
                            )
                        }
                        if (usuarioActual?.rol?.esAdmin == true) {
                            IconButton(
                                onClick = onIrAAdmin,
                                modifier = Modifier.testTag("topbar_admin_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = stringResource(R.string.nav_admin)
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                if (!esPantallaAncha) {
                    val itemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.primary
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp
                    ) {
                        NavigationBarItem(
                            selected = pestanaActual == 0,
                            onClick = { pestanaActual = 0 },
                            colors = itemColors,
                            icon = {
                                Icon(
                                    imageVector = if (pestanaActual == 0) Icons.Filled.Forum else Icons.Outlined.Forum,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_chat)) },
                            modifier = Modifier.testTag("nav_chat")
                        )
                        NavigationBarItem(
                            selected = pestanaActual == 1,
                            onClick = { pestanaActual = 1 },
                            colors = itemColors,
                            icon = {
                                Icon(
                                    imageVector = if (pestanaActual == 1) Icons.Filled.DonutLarge else Icons.Outlined.DonutLarge,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_historias)) },
                            modifier = Modifier.testTag("nav_historias")
                        )
                        NavigationBarItem(
                            selected = pestanaActual == 2,
                            onClick = { pestanaActual = 2 },
                            colors = itemColors,
                            icon = {
                                Icon(
                                    imageVector = if (pestanaActual == 2) Icons.Filled.Groups else Icons.Outlined.Groups,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_comunidades)) },
                            modifier = Modifier.testTag("nav_comunidades")
                        )
                        NavigationBarItem(
                            selected = pestanaActual == 3,
                            onClick = { pestanaActual = 3 },
                            colors = itemColors,
                            icon = {
                                Icon(
                                    imageVector = if (pestanaActual == 3) Icons.Filled.Newspaper else Icons.Outlined.Newspaper,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_muro)) },
                            modifier = Modifier.testTag("nav_muro")
                        )
                        NavigationBarItem(
                            selected = pestanaActual == 4,
                            onClick = { pestanaActual = 4 },
                            colors = itemColors,
                            icon = {
                                Icon(
                                    imageVector = if (pestanaActual == 4) Icons.Filled.Person else Icons.Outlined.Person,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_perfil)) },
                            modifier = Modifier.testTag("nav_perfil")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (esPantallaAncha) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = pestanaActual == 0,
                            onClick = { pestanaActual = 0 },
                            icon = {
                                Icon(
                                    if (pestanaActual == 0) Icons.Filled.Forum else Icons.Outlined.Forum,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_chat)) },
                            modifier = Modifier.testTag("nav_chat")
                        )
                        NavigationRailItem(
                            selected = pestanaActual == 1,
                            onClick = { pestanaActual = 1 },
                            icon = {
                                Icon(
                                    if (pestanaActual == 1) Icons.Filled.DonutLarge else Icons.Outlined.DonutLarge,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_historias)) },
                            modifier = Modifier.testTag("nav_historias")
                        )
                        NavigationRailItem(
                            selected = pestanaActual == 2,
                            onClick = { pestanaActual = 2 },
                            icon = {
                                Icon(
                                    if (pestanaActual == 2) Icons.Filled.Groups else Icons.Outlined.Groups,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_comunidades)) },
                            modifier = Modifier.testTag("nav_comunidades")
                        )
                        NavigationRailItem(
                            selected = pestanaActual == 3,
                            onClick = { pestanaActual = 3 },
                            icon = {
                                Icon(
                                    if (pestanaActual == 3) Icons.Filled.Newspaper else Icons.Outlined.Newspaper,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_muro)) },
                            modifier = Modifier.testTag("nav_muro")
                        )
                        NavigationRailItem(
                            selected = pestanaActual == 4,
                            onClick = { pestanaActual = 4 },
                            icon = {
                                Icon(
                                    if (pestanaActual == 4) Icons.Filled.Person else Icons.Outlined.Person,
                                    contentDescription = null
                                )
                            },
                            label = { Text(stringResource(R.string.nav_perfil)) },
                            modifier = Modifier.testTag("nav_perfil")
                        )
                    }
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    BannerSinConexion(visible = !estaConectado)
                    BannerEstadoSincronizacion(
                        summary = syncSummary,
                        onVincular = { pestanaActual = 4 },
                        onSincronizar = onSincronizarAhora,
                        onReintentar = onReintentarFallidos,
                        onAbrirDiagnostico = { mostrarDiagnosticoSync = true }
                    )

                    if (mostrarBannerNotif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.notificacion_permiso_mensaje),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = {
                                    launcherNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }) {
                                    Text(stringResource(R.string.notificacion_permiso_activar))
                                }
                            }
                        }
                    }

                    when (pestanaActual) {
                        0 -> ChatListScreen(
                            usuarioActual = usuarioActual,
                            onAbrirChat = onAbrirChat,
                            modifier = Modifier.fillMaxSize()
                        )
                        1 -> HistoriasScreen(
                            usuarioActual = usuarioActual,
                            modifier = Modifier.fillMaxSize()
                        )
                        2 -> ComunidadesScreen(
                            usuarioActual = usuarioActual,
                            onAbrirChat = onAbrirChat,
                            modifier = Modifier.fillMaxSize()
                        )
                        3 -> MuroScreen(
                            usuarioActual = usuarioActual,
                            onCrearPublicacion = onCrearPublicacion,
                            onAbrirDetalle = onAbrirDetalle,
                            modifier = Modifier.fillMaxSize()
                        )
                        else -> PerfilScreen(
                            usuarioActual = usuarioActual,
                            onIrAAdmin = onIrAAdmin,
                            onCerrarSesion = onCerrarSesion,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}
