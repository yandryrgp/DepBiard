package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import coil.compose.AsyncImage
import com.example.R
import com.example.domain.model.CategoriaPublicacion
import com.example.domain.model.MensajeChat
import com.example.domain.model.PerfilPublico
import com.example.domain.model.Publicacion
import com.example.domain.model.RolUsuario
import com.example.domain.model.SupabaseConfigStatus
import com.example.domain.model.SyncDiagnosticEntry
import com.example.domain.model.SyncStateSummary
import com.example.domain.model.SyncStatus
import com.example.domain.model.TipoMensaje
import com.example.domain.model.TipoPublicacion
import com.example.ui.theme.DeptBoardThemeTokens
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object DateFormatter {
    private val localeEs = Locale.forLanguageTag("es-ES")

    fun formatearFechaHora(millis: Long): String {
        if (millis <= 0L) return "Ahora"
        val fmt = SimpleDateFormat("d MMM, HH:mm", localeEs)
        return fmt.format(Date(millis))
    }

    fun formatearHora(millis: Long): String {
        if (millis <= 0L) return ""
        val fmt = SimpleDateFormat("HH:mm", localeEs)
        return fmt.format(Date(millis))
    }

    fun formatearTiempoLista(millis: Long): String {
        if (millis <= 0L) return ""
        val hoy = Calendar.getInstance()
        val fecha = Calendar.getInstance().apply { timeInMillis = millis }
        val mismoAnio = hoy.get(Calendar.YEAR) == fecha.get(Calendar.YEAR)
        val diaHoy = hoy.get(Calendar.DAY_OF_YEAR)
        val diaFecha = fecha.get(Calendar.DAY_OF_YEAR)
        return when {
            mismoAnio && diaHoy == diaFecha -> formatearHora(millis)
            mismoAnio && diaHoy - 1 == diaFecha -> "Ayer"
            else -> SimpleDateFormat("dd/MM/yy", localeEs).format(Date(millis))
        }
    }

    fun formatearTiempoRelativo(millis: Long): String {
        if (millis <= 0L) return "Ahora"
        val diffMin = ((System.currentTimeMillis() - millis) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMin < 1L -> "Ahora mismo"
            diffMin < 60L -> "Hace $diffMin min"
            diffMin < 1440L -> "Hoy, ${formatearHora(millis)}"
            else -> "Ayer, ${formatearHora(millis)}"
        }
    }

    fun formatearFechaCorta(millis: Long): String {
        if (millis <= 0L) return "-"
        val fmt = SimpleDateFormat("dd/MM/yyyy", localeEs)
        return fmt.format(Date(millis))
    }

    fun formatearDiaGrupo(millis: Long): String {
        if (millis <= 0L) return "Hoy"
        val hoy = Calendar.getInstance()
        val fecha = Calendar.getInstance().apply { timeInMillis = millis }
        val esMismoAnio = hoy.get(Calendar.YEAR) == fecha.get(Calendar.YEAR)
        val diaHoy = hoy.get(Calendar.DAY_OF_YEAR)
        val diaFecha = fecha.get(Calendar.DAY_OF_YEAR)

        return when {
            esMismoAnio && diaHoy == diaFecha -> "Hoy"
            esMismoAnio && diaHoy - 1 == diaFecha -> "Ayer"
            else -> SimpleDateFormat("EEEE d 'de' MMMM", localeEs)
                .format(Date(millis))
                .replaceFirstChar { it.uppercase(localeEs) }
        }
    }
}

@Composable
fun BannerSinConexion(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.CloudOff,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.estado_sin_conexion),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
fun BannerEstadoSincronizacion(
    summary: SyncStateSummary,
    onVincular: () -> Unit,
    onSincronizar: () -> Unit,
    onReintentar: () -> Unit,
    onAbrirDiagnostico: () -> Unit,
    modifier: Modifier = Modifier
) {
    val totalPendientes = summary.pendientesCount + summary.subidasPendientesCount + summary.esperandoAuthCount
    val visible = summary.sincronizando ||
        !summary.cuentaVinculada ||
        summary.erroresCount > 0 ||
        totalPendientes > 0

    AnimatedVisibility(visible = visible, modifier = modifier) {
        val (bg, fg) = when {
            summary.erroresCount > 0 ->
                MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
            !summary.cuentaVinculada || summary.esperandoAuthCount > 0 ->
                MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
            else ->
                MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        }

        Surface(
            color = bg,
            contentColor = fg,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sync_status_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    summary.sincronizando -> CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = fg
                    )
                    summary.erroresCount > 0 -> Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    !summary.cuentaVinculada -> Icon(
                        imageVector = Icons.Filled.LinkOff,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    else -> Icon(
                        imageVector = Icons.Filled.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }

                val mensaje = when {
                    summary.sincronizando -> stringResource(R.string.sync_en_progreso)
                    !summary.cuentaVinculada -> stringResource(R.string.sync_esperando_vinculacion_banner)
                    summary.erroresCount > 0 || (summary.ultimoError?.contains("permission denied") == true) -> {
                        val detalle = summary.ultimoError?.takeIf { it.isNotBlank() }
                        if (detalle != null && (detalle.contains("permission denied") || detalle.contains("schema.sql") || detalle.contains("RLS"))) {
                            "Esquema Supabase no inicializado en la nube. Copia y ejecuta el script SQL."
                        } else if (detalle != null) {
                            "${stringResource(R.string.sync_error_banner)}: $detalle"
                        } else {
                            "${stringResource(R.string.sync_error_banner)} (${summary.erroresCount})"
                        }
                    }
                    else -> "${stringResource(R.string.sync_pendientes_banner)} ($totalPendientes)"
                }

                Text(
                    text = mensaje,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                when {
                    !summary.cuentaVinculada -> {
                        TextButton(
                            onClick = onVincular,
                            modifier = Modifier.testTag("banner_vincular_button")
                        ) {
                            Text(stringResource(R.string.sync_accion_vincular))
                        }
                    }
                    summary.erroresCount > 0 || (summary.ultimoError?.contains("permission denied") == true) -> {
                        val esErrorEsquema = summary.ultimoError?.let {
                            it.contains("permission denied") || it.contains("RLS") || it.contains("schema.sql")
                        } == true
                        if (esErrorEsquema) {
                            TextButton(
                                onClick = onAbrirDiagnostico,
                                modifier = Modifier.testTag("banner_ver_sql_button")
                            ) {
                                Text("Ver SQL", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            TextButton(onClick = onReintentar) {
                                Text(stringResource(R.string.accion_reintentar))
                            }
                        }
                    }
                    !summary.sincronizando && summary.estaConectado && totalPendientes > 0 -> {
                        TextButton(onClick = onSincronizar) {
                            Text(stringResource(R.string.sync_ahora))
                        }
                    }
                }
                TextButton(
                    onClick = onAbrirDiagnostico,
                    modifier = Modifier.testTag("banner_diagnostico_button")
                ) {
                    Text(stringResource(R.string.sync_accion_diagnostico))
                }
            }
        }
    }
}

@Composable
fun ChipEstadoSync(
    syncStatus: SyncStatus,
    modifier: Modifier = Modifier
) {
    if (syncStatus == SyncStatus.SINCRONIZADO) return

    val (bg, fg, icon, label) = when (syncStatus) {
        SyncStatus.PENDIENTE -> Quadruple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            Icons.Filled.Schedule,
            "Pendiente"
        )
        SyncStatus.SINCRONIZANDO -> Quadruple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            Icons.Filled.Sync,
            "Sincronizando"
        )
        SyncStatus.ESPERANDO_AUTH -> Quadruple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            Icons.Filled.LinkOff,
            "Solo local"
        )
        SyncStatus.ERROR -> Quadruple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            Icons.Filled.ErrorOutline,
            "Error sync"
        )
        SyncStatus.SINCRONIZADO -> return
    }

    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = bg,
        contentColor = fg,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = syncStatus.etiqueta,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

@Composable
fun DialogoDiagnosticoSync(
    configStatus: SupabaseConfigStatus,
    syncSummary: SyncStateSummary,
    logs: List<SyncDiagnosticEntry>,
    onSincronizar: () -> Unit,
    onReintentar: () -> Unit,
    onCerrar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(stringResource(R.string.sync_diagnostico_titulo)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Servidor Supabase: ${if (configStatus.servidorConfigurado) configStatus.serverUrl else "No configurado"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Paquete Android: ${configStatus.applicationId}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Bucket Storage: ${configStatus.storageBucket.ifBlank { "No configurado" }}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Sesión Supabase Auth: ${configStatus.supabaseUserId ?: "No iniciada"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Realtime: ${if (configStatus.realtimeActivo) "Conectado" else "En espera / Polling"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    text = "Red: ${if (syncSummary.estaConectado) "Conectado" else "Sin conexión"} · " +
                        "Pendientes: ${syncSummary.pendientesCount + syncSummary.subidasPendientesCount} · " +
                        "En espera auth: ${syncSummary.esperandoAuthCount} · " +
                        "Fallidos: ${syncSummary.erroresCount}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                syncSummary.ultimaSincronizacionMillis?.let { ts ->
                    Text(
                        text = "Última sincronización: ${DateFormatter.formatearFechaHora(ts)}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                syncSummary.ultimoError?.takeIf { it.isNotBlank() }?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Último error: $err",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
                if (configStatus.notas.isNotEmpty()) {
                    HorizontalDivider()
                    configStatus.notas.forEach { nota ->
                        Text("• $nota", style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
                var diagnosticoCopiado by remember { mutableStateOf(false) }
                val clipboardManager = LocalClipboardManager.current

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Informe de diagnóstico",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "Copia el estado de conexión, configuración, contadores, último error y todos los eventos registrados para compartir el diagnóstico. No copia el script SQL ni credenciales.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        OutlinedButton(
                            onClick = {
                                val informe = buildString {
                                    appendLine("DEPTBOARD - INFORME DE DIAGNÓSTICO")
                                    appendLine("Generado: ${DateFormatter.formatearFechaHora(System.currentTimeMillis())}")
                                    appendLine()
                                    appendLine("=== CONFIGURACIÓN ===")
                                    appendLine("Servidor configurado: ${configStatus.servidorConfigurado}")
                                    appendLine("URL del servidor: ${configStatus.serverUrl.ifBlank { "No configurada" }}")
                                    appendLine("Paquete Android: ${configStatus.applicationId}")
                                    appendLine("Bucket Storage: ${configStatus.storageBucket.ifBlank { "No configurado" }}")
                                    appendLine("Sesión Auth: ${if (configStatus.supabaseUserId.isNullOrBlank()) "No iniciada" else "Activa"}")
                                    appendLine("UID Supabase: ${configStatus.supabaseUserId ?: "No disponible"}")
                                    appendLine("Realtime: ${if (configStatus.realtimeActivo) "Conectado" else "Desconectado / Polling"}")
                                    appendLine()
                                    appendLine("=== ESTADO DE SINCRONIZACIÓN ===")
                                    appendLine("Red: ${if (syncSummary.estaConectado) "Conectada" else "Sin conexión"}")
                                    appendLine("Cuenta vinculada: ${syncSummary.cuentaVinculada}")
                                    appendLine("Sincronizando: ${syncSummary.sincronizando}")
                                    appendLine("Pendientes: ${syncSummary.pendientesCount}")
                                    appendLine("Subidas pendientes: ${syncSummary.subidasPendientesCount}")
                                    appendLine("Esperando autenticación: ${syncSummary.esperandoAuthCount}")
                                    appendLine("Errores/fallidos: ${syncSummary.erroresCount}")
                                    appendLine("Última sincronización: ${syncSummary.ultimaSincronizacionMillis?.let(DateFormatter::formatearFechaHora) ?: "Nunca"}")
                                    appendLine("Último error: ${syncSummary.ultimoError ?: "Ninguno"}")
                                    appendLine()
                                    appendLine("=== NOTAS DE CONFIGURACIÓN ===")
                                    if (configStatus.notas.isEmpty()) appendLine("Sin notas.")
                                    configStatus.notas.forEach { appendLine("- $it") }
                                    appendLine()
                                    appendLine("=== REGISTRO COMPLETO (${logs.size} eventos) ===")
                                    if (logs.isEmpty()) {
                                        appendLine("No hay eventos registrados.")
                                    } else {
                                        logs.forEach { entry ->
                                            appendLine("[${DateFormatter.formatearFechaHora(entry.timestampMillis)}] [${entry.nivel}] [${entry.origen}] ${entry.mensaje}")
                                        }
                                    }
                                }
                                val seguro = informe
                                    .replace(Regex("(?i)(access_token|refresh_token|authorization|apikey|api_key)\\s*[:=]\\s*[^\\s,;]+"), "$1=[REDACTADO]")
                                    .replace(Regex("(?i)Bearer\\s+[^\\s]+"), "Bearer [REDACTADO]")
                                clipboardManager.setText(AnnotatedString(seguro))
                                diagnosticoCopiado = true
                            },
                            modifier = Modifier.fillMaxWidth().testTag("copiar_diagnostico_button")
                        ) {
                            Icon(
                                imageVector = if (diagnosticoCopiado) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (diagnosticoCopiado) "¡Diagnóstico copiado!" else "Copiar diagnóstico completo")
                        }
                    }
                }
                if (logs.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = "Registro reciente (${logs.size})",
                        style = MaterialTheme.typography.labelMedium
                    )
                    logs.take(15).forEach { entry ->
                        Text(
                            text = "[${DateFormatter.formatearHora(entry.timestampMillis)}] ${entry.nivel}/${entry.origen}: ${entry.mensaje}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (syncSummary.erroresCount > 0 || syncSummary.esperandoAuthCount > 0) {
                    TextButton(onClick = onReintentar) {
                        Text(stringResource(R.string.sync_reintentar_fallidos))
                    }
                }
                Button(
                    onClick = onSincronizar,
                    enabled = syncSummary.cuentaVinculada && syncSummary.estaConectado && !syncSummary.sincronizando
                ) {
                    Text(stringResource(R.string.sync_ahora))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) {
                Text(stringResource(R.string.accion_volver))
            }
        }
    )
}

@Composable
fun EstadoCarga(
    mensaje: String = stringResource(R.string.estado_cargando),
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator()
            Text(
                text = mensaje,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun EstadoError(
    mensaje: String,
    onReintentar: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = mensaje,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (onReintentar != null) {
                Button(
                    onClick = onReintentar,
                    modifier = Modifier.testTag("retry_button")
                ) {
                    Text(stringResource(R.string.accion_reintentar))
                }
            }
        }
    }
}

@Composable
fun EstadoVacio(
    icono: ImageVector,
    titulo: String,
    subtitulo: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(68.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icono,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = titulo,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitulo,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun AvatarUsuario(
    nombre: String,
    fotoUrl: String?,
    tamano: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val inicial = nombre.trim().removePrefix("@").firstOrNull()?.uppercaseChar()?.toString() ?: "D"
    if (!fotoUrl.isNullOrBlank()) {
        AsyncImage(
            model = fotoUrl,
            contentDescription = "Avatar de $nombre",
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(tamano)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
    } else {
        Box(
            modifier = modifier
                .size(tamano)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = inicial,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun BadgeRol(rol: RolUsuario, modifier: Modifier = Modifier) {
    val (bg, fg) = when (rol) {
        RolUsuario.ADMIN -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        RolUsuario.EDITOR -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        RolUsuario.MIEMBRO -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = bg,
        contentColor = fg,
        modifier = modifier
    ) {
        Text(
            text = rol.etiqueta,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun BadgeCategoria(categoria: CategoriaPublicacion, modifier: Modifier = Modifier) {
    val (bg, fg) = when (categoria) {
        CategoriaPublicacion.OFICIAL -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        CategoriaPublicacion.AVISO -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        CategoriaPublicacion.ENLACE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        CategoriaPublicacion.DOCUMENTACION -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = MaterialTheme.shapes.extraSmall,
        color = bg,
        contentColor = fg,
        modifier = modifier
    ) {
        Text(
            text = categoria.etiqueta.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TarjetaPublicacion(
    publicacion: Publicacion,
    autor: PerfilPublico?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nombreAutor = autor?.nombreParaMostrar ?: "Miembro del departamento"
    val iconoTipo = when (publicacion.tipo) {
        TipoPublicacion.FOTO -> Icons.Filled.Image
        TipoPublicacion.DOCUMENTO -> Icons.Filled.Description
        TipoPublicacion.ENLACE -> Icons.Filled.Link
        TipoPublicacion.TEXTO -> Icons.AutoMirrored.Filled.Article
    }

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (publicacion.destacada) 1.5.dp else 1.dp,
            color = if (publicacion.destacada) {
                MaterialTheme.colorScheme.tertiary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (publicacion.destacada) 2.dp else 0.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag("publicacion_card_${publicacion.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BadgeCategoria(categoria = publicacion.categoria)
                    if (publicacion.destacada) {
                        Surface(
                            shape = MaterialTheme.shapes.extraSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            contentColor = MaterialTheme.colorScheme.onTertiary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PushPin,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = stringResource(R.string.badge_destacada),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                    ChipEstadoSync(syncStatus = publicacion.syncStatus)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = iconoTipo,
                    contentDescription = publicacion.tipo.etiqueta,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = publicacion.titulo,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = publicacion.texto,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            if (publicacion.tipo == TipoPublicacion.FOTO && !publicacion.url.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                AsyncImage(
                    model = publicacion.url,
                    contentDescription = publicacion.titulo,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(MaterialTheme.shapes.small)
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AvatarUsuario(
                    nombre = nombreAutor,
                    fotoUrl = autor?.fotoUrl,
                    tamano = 28.dp
                )
                Text(
                    text = nombreAutor,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = DateFormatter.formatearFechaHora(publicacion.fechaMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun DialogoConfirmacion(
    titulo: String,
    mensaje: String,
    textoConfirmar: String = stringResource(R.string.accion_confirmar),
    esDestructivo: Boolean = false,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = { Text(mensaje) },
        confirmButton = {
            Button(
                onClick = onConfirmar,
                modifier = Modifier.testTag("dialog_confirm_button")
            ) {
                Text(textoConfirmar)
            }
        },
        dismissButton = {
            TextButton(onClick = onCancelar) {
                Text(stringResource(R.string.accion_cancelar))
            }
        }
    )
}

fun generarBitmapQr(contenido: String, ancho: Int = 512, alto: Int = 512): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1)
    val bitMatrix = QRCodeWriter().encode(contenido, BarcodeFormat.QR_CODE, ancho, alto, hints)
    val bmp = Bitmap.createBitmap(ancho, alto, Bitmap.Config.RGB_565)
    for (x in 0 until ancho) {
        for (y in 0 until alto) {
            bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    return bmp
}

@Composable
fun QrCodeImage(codigo: String, modifier: Modifier = Modifier) {
    val bitmap = remember(codigo) {
        generarBitmapQr(codigo)
    }
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = "Código QR de invitación $codigo",
        modifier = modifier.size(190.dp)
    )
}

fun decodificarQrDesdeUri(context: Context, uri: Uri): String? {
    return try {
        val inputStream = context.contentResolver.openInputStream(uri)
        val bitmap = BitmapFactory.decodeStream(inputStream)
        inputStream?.close()
        if (bitmap == null) return null

        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        val source = RGBLuminanceSource(width, height, pixels)
        val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
        val result = MultiFormatReader().decode(binaryBitmap)
        result.text
    } catch (e: Exception) {
        null
    }
}

/**
 * Avatar con anillo segmentado estilo WhatsApp Estados.
 * Muestra arcos verdes si hay historias pendientes por ver y grises si todas fueron vistas.
 */
@Composable
fun AvatarConAnilloHistoria(
    nombre: String,
    fotoUrl: String?,
    totalSegmentos: Int,
    tieneNoVistas: Boolean,
    tamano: Dp = 56.dp,
    mostrarBotonMas: Boolean = false,
    modifier: Modifier = Modifier
) {
    val extra = DeptBoardThemeTokens.extraColors
    val colorAnillo = if (tieneNoVistas) extra.storyRingActive else extra.storyRingSeen

    Box(
        modifier = modifier.size(tamano + 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (totalSegmentos > 0) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 2.6.dp.toPx()
                val inset = strokeWidth / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val count = totalSegmentos.coerceAtMost(8)
                val gap = if (count > 1) 8f else 0f
                val sweep = (360f - count * gap) / count

                for (i in 0 until count) {
                    drawArc(
                        color = colorAnillo,
                        startAngle = -90f + i * (sweep + gap) + gap / 2f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                    )
                }
            }
        }

        AvatarUsuario(
            nombre = nombre,
            fotoUrl = fotoUrl,
            tamano = tamano
        )

        if (mostrarBotonMas) {
            Surface(
                shape = CircleShape,
                color = extra.storyRingActive,
                contentColor = extra.onUnreadBadge,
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
    }
}

/**
 * Iconos de verificación de envío estilo WhatsApp mapeados directamente al SyncStatus real.
 */
@Composable
fun WhatsAppTickIcon(
    syncStatus: SyncStatus,
    modifier: Modifier = Modifier,
    tamano: Dp = 15.dp
) {
    val extra = DeptBoardThemeTokens.extraColors
    when (syncStatus) {
        SyncStatus.SINCRONIZADO -> Icon(
            imageVector = Icons.Filled.DoneAll,
            contentDescription = syncStatus.etiqueta,
            tint = extra.tickRead,
            modifier = modifier.size(tamano)
        )
        SyncStatus.SINCRONIZANDO -> Icon(
            imageVector = Icons.Filled.Done,
            contentDescription = syncStatus.etiqueta,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(tamano)
        )
        SyncStatus.PENDIENTE,
        SyncStatus.ESPERANDO_AUTH -> Icon(
            imageVector = Icons.Filled.Schedule,
            contentDescription = syncStatus.etiqueta,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.size(tamano - 1.dp)
        )
        SyncStatus.ERROR -> Icon(
            imageVector = Icons.Filled.ErrorOutline,
            contentDescription = syncStatus.etiqueta,
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier.size(tamano)
        )
    }
}

/**
 * Fondo de conversación con textura geométrica sutil estilo WhatsApp sobre el tono cálido/oscuro.
 */
@Composable
fun ChatWallpaperBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val extra = DeptBoardThemeTokens.extraColors
    Box(
        modifier = modifier.background(extra.chatWallpaper)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 52.dp.toPx()
            val motifColor = extra.chatWallpaperPattern.copy(alpha = 0.34f)
            val cols = (size.width / step).toInt() + 2
            val rows = (size.height / step).toInt() + 2

            for (row in 0 until rows) {
                for (col in 0 until cols) {
                    val x = col * step + if (row % 2 == 1) step * 0.5f else 0f
                    val y = row * step
                    when ((row + col) % 3) {
                        0 -> {
                            drawRoundRect(
                                color = motifColor,
                                topLeft = Offset(x, y),
                                size = Size(12.dp.toPx(), 8.dp.toPx()),
                                cornerRadius = CornerRadius(3.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        1 -> {
                            drawCircle(
                                color = motifColor,
                                radius = 4.dp.toPx(),
                                center = Offset(x + 6.dp.toPx(), y + 5.dp.toPx()),
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                        else -> {
                            drawCircle(
                                color = motifColor,
                                radius = 1.6.dp.toPx(),
                                center = Offset(x + 5.dp.toPx(), y + 5.dp.toPx())
                            )
                        }
                    }
                }
            }
        }
        content()
    }
}

/**
 * Burbuja de mensaje estilo WhatsApp con esquina direccional, marca de hora integrada y doble check real.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BurbujaWhatsApp(
    mensaje: MensajeChat,
    nombreAutor: String,
    fotoAutor: String?,
    esMio: Boolean,
    puedeEliminar: Boolean,
    onEliminar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extra = DeptBoardThemeTokens.extraColors
    val bubbleShape = RoundedCornerShape(
        topStart = if (esMio) 14.dp else 4.dp,
        topEnd = if (esMio) 4.dp else 14.dp,
        bottomStart = 14.dp,
        bottomEnd = 14.dp
    )
    val bubbleBg = if (esMio) extra.outgoingBubble else extra.incomingBubble
    val bubbleFg = if (esMio) extra.onOutgoingBubble else extra.onIncomingBubble

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (esMio) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!esMio) {
            AvatarUsuario(nombre = nombreAutor, fotoUrl = fotoAutor, tamano = 30.dp)
            Spacer(modifier = Modifier.width(6.dp))
        }

        Surface(
            shape = bubbleShape,
            color = bubbleBg,
            contentColor = bubbleFg,
            shadowElevation = 1.dp,
            modifier = Modifier
                .widthIn(min = 96.dp, max = 304.dp)
                .combinedClickable(
                    onClick = {},
                    onLongClick = { if (puedeEliminar) onEliminar() }
                )
        ) {
            Column(
                modifier = Modifier.padding(
                    start = 10.dp,
                    end = 10.dp,
                    top = 7.dp,
                    bottom = 6.dp
                )
            ) {
                if (!esMio || puedeEliminar) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (!esMio) {
                            Text(
                                text = nombreAutor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        } else {
                            Spacer(modifier = Modifier.width(1.dp))
                        }
                        if (puedeEliminar) {
                            IconButton(
                                onClick = onEliminar,
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = stringResource(R.string.accion_eliminar),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                if (mensaje.tipo == TipoMensaje.IMAGEN && !mensaje.url.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    AsyncImage(
                        model = mensaje.url,
                        contentDescription = "Imagen compartida en el chat",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(MaterialTheme.shapes.small)
                    )
                    if (mensaje.texto.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                if (mensaje.texto.isNotBlank()) {
                    Text(
                        text = mensaje.texto,
                        style = MaterialTheme.typography.bodyMedium,
                        color = bubbleFg
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (mensaje.syncStatus == SyncStatus.ESPERANDO_AUTH || mensaje.syncStatus == SyncStatus.ERROR) {
                        Text(
                            text = if (mensaje.syncStatus == SyncStatus.ERROR) "Error" else "Local",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = DateFormatter.formatearHora(mensaje.fechaMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (esMio) {
                        WhatsAppTickIcon(syncStatus = mensaje.syncStatus)
                    }
                }
            }
        }
    }
}
