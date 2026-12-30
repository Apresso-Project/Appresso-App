package com.appresso.app.ui.caja

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.caja.EstadoSolicitud
import com.appresso.app.data.caja.SolicitudRetiro
import com.appresso.app.ui.pagos.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")

internal fun fechaHora(instante: Instant): String =
    FORMATO_FECHA_HORA.format(instante.atZone(ZoneId.systemDefault()))

/**
 * Lista de solicitudes de retiro (6.3.2). Con [puedeDecidir] (administrador), cada pendiente tiene
 * «Aprobar» y «Rechazar»; sin él (cajero) solo se ve el estado de cada una. El estado siempre va
 * escrito, no solo con color. Sin lógica: todo viene de [SolicitudesRetiroViewModel].
 */
@Composable
fun ListaSolicitudesRetiro(
    estado: SolicitudesUiState,
    puedeDecidir: Boolean,
    onAprobar: (SolicitudRetiro) -> Unit,
    onRechazar: (SolicitudRetiro) -> Unit,
    onConfirmarDecision: () -> Unit,
    onCancelarDecision: () -> Unit,
    onReintentar: () -> Unit,
    onDescartarAviso: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        estado.aviso?.let { aviso ->
            item(key = "aviso") { Aviso(aviso, onDescartarAviso) }
        }
        if (estado.errorCarga) {
            item(key = "error") {
                Column {
                    Text(stringResource(R.string.solicitudes_error_carga), color = AppressoTheme.colores.error, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onReintentar) { Text(stringResource(R.string.caja_reintentar)) }
                }
            }
        }

        item(key = "titulo-pendientes") { Subtitulo(stringResource(R.string.solicitudes_pendientes)) }
        if (estado.pendientes.isEmpty()) {
            item(key = "sin-pendientes") {
                Text(
                    text = stringResource(
                        if (estado.cargando) R.string.caja_saldo_cargando else R.string.solicitudes_sin_pendientes,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppressoTheme.colores.textoSecundario,
                )
            }
        }
        items(estado.pendientes, key = { it.id }) { solicitud ->
            TarjetaSolicitud(
                solicitud = solicitud,
                puedeDecidir = puedeDecidir,
                enviando = estado.decidiendo == solicitud.id,
                bloqueado = estado.decidiendo != null,
                onAprobar = { onAprobar(solicitud) },
                onRechazar = { onRechazar(solicitud) },
            )
        }

        if (estado.resueltas.isNotEmpty()) {
            item(key = "titulo-resueltas") { Subtitulo(stringResource(R.string.solicitudes_resueltas)) }
            items(estado.resueltas, key = { it.id }) { solicitud ->
                TarjetaSolicitud(
                    solicitud = solicitud,
                    puedeDecidir = false,
                    enviando = false,
                    bloqueado = true,
                    onAprobar = {},
                    onRechazar = {},
                )
            }
        }
    }

    estado.porConfirmar?.let { (solicitud, aprobar) ->
        val valor = formatoPesos(solicitud.valor)
        AlertDialog(
            onDismissRequest = onCancelarDecision,
            title = {
                Text(
                    stringResource(
                        if (aprobar) R.string.solicitudes_confirmar_aprobar else R.string.solicitudes_confirmar_rechazar,
                        valor,
                        solicitud.cajero,
                    ),
                )
            },
            text = {
                Text(
                    stringResource(
                        if (aprobar) R.string.solicitudes_confirmar_aprobar_aviso else R.string.solicitudes_confirmar_rechazar_aviso,
                        valor,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmarDecision) {
                    Text(stringResource(if (aprobar) R.string.solicitudes_si_aprobar else R.string.solicitudes_si_rechazar))
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelarDecision) { Text(stringResource(R.string.caja_cancelar)) }
            },
        )
    }
}

@Composable
private fun Subtitulo(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Aviso(aviso: AvisoSolicitudes, onDescartar: () -> Unit) {
    val (texto, color) = when (aviso) {
        is AvisoSolicitudes.Aprobada ->
            stringResource(R.string.solicitudes_aviso_aprobada, formatoPesos(aviso.solicitud.valor)) to AppressoTheme.colores.exito
        is AvisoSolicitudes.Rechazada -> stringResource(R.string.solicitudes_aviso_rechazada) to AppressoTheme.colores.texto
        is AvisoSolicitudes.NoAplicada ->
            (aviso.mensajeServidor ?: stringResource(R.string.solicitudes_aviso_no_aplicada)) to AppressoTheme.colores.error
        AvisoSolicitudes.Incierta -> stringResource(R.string.solicitudes_aviso_incierta) to AppressoTheme.colores.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AppressoTheme.colores.superficie)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(texto, color = color, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onDescartar) { Text(stringResource(R.string.solicitudes_entendido)) }
    }
}

@Composable
private fun TarjetaSolicitud(
    solicitud: SolicitudRetiro,
    puedeDecidir: Boolean,
    enviando: Boolean,
    bloqueado: Boolean,
    onAprobar: () -> Unit,
    onRechazar: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppressoTheme.colores.superficie)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatoPesos(solicitud.valor),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = AppressoTheme.colores.primario,
                modifier = Modifier.weight(1f),
            )
            EtiquetaEstado(solicitud.estado)
        }
        Text(solicitud.motivo, style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.texto)
        Text(
            text = stringResource(R.string.solicitudes_pedida_por, solicitud.cajero, fechaHora(solicitud.fechaSolicitud)),
            style = MaterialTheme.typography.bodySmall,
            color = AppressoTheme.colores.textoSecundario,
        )
        val resolvio = solicitud.resueltaPor
        val cuando = solicitud.fechaResolucion
        if (resolvio != null && cuando != null) {
            Text(
                text = stringResource(
                    if (solicitud.estado == EstadoSolicitud.APROBADA) R.string.solicitudes_aprobada_por else R.string.solicitudes_rechazada_por,
                    resolvio,
                    fechaHora(cuando),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = AppressoTheme.colores.textoSecundario,
            )
        }
        if (puedeDecidir && solicitud.estado == EstadoSolicitud.PENDIENTE) {
            if (enviando) {
                Text(stringResource(R.string.solicitudes_enviando), color = AppressoTheme.colores.textoSecundario, style = MaterialTheme.typography.bodyMedium)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAprobar,
                        enabled = !bloqueado,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.exito),
                    ) { Text(stringResource(R.string.solicitudes_aprobar)) }
                    OutlinedButton(
                        onClick = onRechazar,
                        enabled = !bloqueado,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.solicitudes_rechazar), color = AppressoTheme.colores.error) }
                }
            }
        }
    }
}

/** El estado escrito sobre un fondo de color: se entiende también sin distinguir colores. */
@Composable
private fun EtiquetaEstado(estado: EstadoSolicitud) {
    val (texto, color) = when (estado) {
        EstadoSolicitud.PENDIENTE -> R.string.solicitudes_estado_pendiente to AppressoTheme.colores.advertencia
        EstadoSolicitud.APROBADA -> R.string.solicitudes_estado_aprobada to AppressoTheme.colores.exito
        EstadoSolicitud.RECHAZADA -> R.string.solicitudes_estado_rechazada to AppressoTheme.colores.error
    }
    Text(
        text = stringResource(texto),
        style = MaterialTheme.typography.labelLarge,
        color = if (estado == EstadoSolicitud.PENDIENTE) AppressoTheme.colores.sobreAdvertencia else AppressoTheme.colores.sobreColor,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Preview(showBackground = true, widthDp = 360, heightDp = 700)
@Composable
private fun ListaSolicitudesPreview() {
    val ahora = Instant.parse("2026-12-06T19:30:00Z")
    AppressoTheme {
        ListaSolicitudesRetiro(
            estado = SolicitudesUiState(
                cargando = false,
                solicitudes = listOf(
                    SolicitudRetiro(1, BigDecimal("20000"), "Compra de hielo", EstadoSolicitud.PENDIENTE, ahora, "Carlos"),
                    SolicitudRetiro(
                        2, BigDecimal("5000"), "Domicilio", EstadoSolicitud.APROBADA, ahora, "Carlos", "Laura", ahora,
                    ),
                ),
            ),
            puedeDecidir = true,
            onAprobar = {},
            onRechazar = {},
            onConfirmarDecision = {},
            onCancelarDecision = {},
            onReintentar = {},
            onDescartarAviso = {},
        )
    }
}
