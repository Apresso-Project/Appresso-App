package com.appresso.app.ui.caja

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.caja.MedioCaja
import com.appresso.app.data.caja.MovimientoHistorial
import com.appresso.app.data.caja.TipoMovimientoCaja
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.pagos.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme
import java.math.BigDecimal
import java.time.Instant

/**
 * Historial de caja (6.3.2, RF-37). Cada movimiento muestra valor, concepto, fecha y quién lo registró;
 * los retiros aprobados, además, el administrador que los autorizó. Tocarlo abre el detalle completo.
 * Sin lógica: todo viene de [HistorialCajaViewModel].
 */
@Composable
fun HistorialCajaScreen(
    estado: HistorialUiState,
    onCargarMas: () -> Unit,
    onReintentar: () -> Unit,
    onSeleccionar: (MovimientoHistorial) -> Unit,
    onCerrarDetalle: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PantallaProvisional(titulo = stringResource(R.string.historial_titulo), modifier = modifier) {
        LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (estado.cargando && estado.movimientos.isEmpty()) {
                item(key = "cargando") { Text(stringResource(R.string.caja_saldo_cargando), color = AppressoTheme.colores.textoSecundario) }
            } else if (!estado.cargando && !estado.error && estado.movimientos.isEmpty()) {
                item(key = "vacio") { Text(stringResource(R.string.historial_vacio), color = AppressoTheme.colores.textoSecundario) }
            }
            items(estado.movimientos, key = { it.id }) { movimiento ->
                FilaMovimiento(movimiento, onClick = { onSeleccionar(movimiento) })
            }
            if (estado.error) {
                item(key = "error") {
                    Column {
                        Text(stringResource(R.string.historial_error), color = AppressoTheme.colores.error, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = if (estado.movimientos.isEmpty()) onReintentar else onCargarMas) {
                            Text(stringResource(R.string.caja_reintentar))
                        }
                    }
                }
            } else if (estado.hayMas) {
                item(key = "mas") {
                    TextButton(onClick = onCargarMas, enabled = !estado.cargandoMas, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(if (estado.cargandoMas) R.string.caja_saldo_cargando else R.string.historial_cargar_mas))
                    }
                }
            }
        }
        OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.caja_volver))
        }
    }

    estado.seleccionado?.let { DetalleMovimiento(it, onCerrarDetalle) }
}

@Composable
private fun textoTipo(m: MovimientoHistorial): String = stringResource(
    when (m.tipo) {
        TipoMovimientoCaja.PAGO -> R.string.historial_tipo_pago
        TipoMovimientoCaja.INGRESO -> R.string.historial_tipo_ingreso
        TipoMovimientoCaja.RETIRO -> if (m.esRetiroSolicitado) R.string.historial_tipo_retiro_solicitado else R.string.historial_tipo_retiro
    },
)

@Composable
private fun textoMedio(medio: MedioCaja): String = stringResource(
    if (medio == MedioCaja.EFECTIVO) R.string.historial_medio_efectivo else R.string.historial_medio_transferencia,
)

/** «+ $20.000» o «− $20.000»: el signo va escrito, no solo con color. */
private fun valorConSigno(m: MovimientoHistorial): String = (if (m.resta) "− " else "+ ") + formatoPesos(m.valor)

@Composable
private fun textoRegistro(m: MovimientoHistorial): String = stringResource(
    if (m.esRetiroSolicitado) R.string.historial_solicitado_por else R.string.historial_registrado_por,
    m.registradoPor,
)

@Composable
private fun FilaMovimiento(m: MovimientoHistorial, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(AppressoTheme.colores.superficie)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = textoTipo(m) + " · " + textoMedio(m.medio),
                style = MaterialTheme.typography.labelLarge,
                color = AppressoTheme.colores.textoSecundario,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = valorConSigno(m),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (m.resta) AppressoTheme.colores.error else AppressoTheme.colores.exito,
            )
        }
        Text(m.concepto, style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.texto)
        Text(fechaHora(m.fecha) + " · " + textoRegistro(m), style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.textoSecundario)
        m.autorizadoPor?.let {
            Text(stringResource(R.string.historial_autorizado_por, it), style = MaterialTheme.typography.bodySmall, color = AppressoTheme.colores.primario)
        }
    }
}

@Composable
private fun DetalleMovimiento(m: MovimientoHistorial, onCerrar: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text(textoTipo(m) + " · " + valorConSigno(m)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Dato(R.string.historial_dato_concepto, m.concepto)
                Dato(R.string.historial_dato_medio, textoMedio(m.medio))
                Dato(R.string.historial_dato_fecha, fechaHora(m.fecha))
                Dato(
                    if (m.esRetiroSolicitado) R.string.historial_dato_solicitante else R.string.historial_dato_registro,
                    m.registradoPor,
                )
                m.autorizadoPor?.let { Dato(R.string.historial_dato_autorizacion, it) }
                m.comandaId?.let { Dato(R.string.historial_dato_comanda, "#$it") }
                m.solicitudRetiroId?.let { Dato(R.string.historial_dato_solicitud, "#$it") }
            }
        },
        confirmButton = { TextButton(onClick = onCerrar) { Text(stringResource(R.string.solicitudes_entendido)) } },
    )
}

@Composable
private fun Dato(etiqueta: Int, valor: String) {
    Column {
        Text(stringResource(etiqueta), style = MaterialTheme.typography.labelMedium, color = AppressoTheme.colores.textoSecundario)
        Text(valor, style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.texto)
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 700)
@Composable
private fun HistorialPreview() {
    val ahora = Instant.parse("2026-12-06T19:30:00Z")
    AppressoTheme {
        HistorialCajaScreen(
            estado = HistorialUiState(
                cargando = false,
                pagina = 0,
                hayMas = true,
                movimientos = listOf(
                    MovimientoHistorial(
                        3, TipoMovimientoCaja.RETIRO, MedioCaja.EFECTIVO, BigDecimal("20000"), "Compra de hielo", ahora,
                        "Carlos", "Laura", solicitudRetiroId = 7,
                    ),
                    MovimientoHistorial(
                        2, TipoMovimientoCaja.PAGO, MedioCaja.TRANSFERENCIA, BigDecimal("35500"),
                        "Pago de la comanda 12 (Mesa 4)", ahora, "Carlos", comandaId = 12,
                    ),
                ),
            ),
            onCargarMas = {},
            onReintentar = {},
            onSeleccionar = {},
            onCerrarDetalle = {},
            onVolver = {},
        )
    }
}
