package com.appresso.app.ui.pagos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.pagos.MedioPago
import com.appresso.app.ui.componentes.MarcoSeccion
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Confirmación de pago (SCRUM-110): resumen de la comanda, elección del medio (efectivo o
 * transferencia, según el rol) y botón para confirmar. Con transferencia muestra el QR del
 * establecimiento (6.2.1) y el mismo botón sirve para confirmar tras revisar el comprobante.
 * Al registrarse el pago muestra el resultado.
 * Sin lógica: todo viene de [PagoViewModel].
 */
@Composable
fun PagoScreen(
    estado: PagoUiState,
    onSeleccionarMedio: (MedioPago) -> Unit,
    onConfirmar: () -> Unit,
    onActualizar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    onReintentarQr: () -> Unit = {},
) {
    MarcoSeccion(titulo = stringResource(R.string.pago_titulo), modifier = modifier) {
        val pagado = estado.pagado
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (pagado != null) {
                Text(
                    text = stringResource(R.string.pago_registrado),
                    style = MaterialTheme.typography.titleLarge,
                    color = AppressoTheme.colores.exito,
                )
                if (estado.yaEstabaRegistrado) {
                    Text(
                        text = stringResource(R.string.pago_ya_estaba_registrado),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppressoTheme.colores.textoSecundario,
                    )
                }
                Text(
                    text = stringResource(R.string.pago_resumen_comanda, pagado.comandaId, pagado.mesa),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppressoTheme.colores.texto,
                )
                Text(
                    text = stringResource(R.string.pago_resumen_valor, formatoPesos(pagado.valor)),
                    style = MaterialTheme.typography.headlineSmall,
                    color = AppressoTheme.colores.primario,
                )
                Text(
                    text = stringResource(R.string.pago_resumen_medio, etiquetaDe(pagado.medio)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppressoTheme.colores.texto,
                )
                // 7.2.1: el personal le dice al cliente cuántos puntos lleva.
                pagado.cliente?.let { cliente ->
                    Text(
                        text = textoPuntosCliente(cliente.nombre, cliente.puntos),
                        style = MaterialTheme.typography.titleMedium,
                        color = AppressoTheme.colores.exito,
                    )
                    if (!estado.yaEstabaRegistrado) {
                        Text(
                            text = stringResource(R.string.pago_punto_sumado),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppressoTheme.colores.textoSecundario,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.pago_resumen_usuario, pagado.confirmadoPorNombre),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppressoTheme.colores.textoSecundario,
                )
                Text(
                    text = stringResource(R.string.pago_comanda_cerrada),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppressoTheme.colores.textoSecundario,
                )
            } else {
                val mesa = estado.mesa
                val total = estado.total
                Text(
                    text = if (mesa != null) {
                        stringResource(R.string.pago_resumen_comanda, estado.comandaId, mesa)
                    } else {
                        stringResource(R.string.pago_resumen_comanda_sin_mesa, estado.comandaId)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = AppressoTheme.colores.texto,
                )
                if (total != null) {
                    Text(
                        text = stringResource(R.string.pago_total, formatoPesos(total)),
                        style = MaterialTheme.typography.headlineSmall,
                        color = AppressoTheme.colores.primario,
                    )
                }
                if (estado.cargandoComanda) {
                    Text(
                        text = stringResource(R.string.pago_cargando_comanda),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppressoTheme.colores.textoSecundario,
                    )
                } else if (estado.totalPendiente != null && !estado.procesando && estado.error == null) {
                    Text(stringResource(R.string.pago_intento_pendiente), color = AppressoTheme.colores.textoSecundario)
                } else if (estado.comanda != null && !estado.disponibleParaCobrar && estado.totalPendiente == null && estado.error == null) {
                    Text(stringResource(R.string.pago_comanda_no_cobrable), color = AppressoTheme.colores.textoSecundario)
                }

                if (estado.medios.isEmpty()) {
                    Text(
                        text = stringResource(R.string.pago_sin_medios),
                        style = MaterialTheme.typography.bodyLarge,
                        color = AppressoTheme.colores.texto,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.pago_elige_medio),
                        style = MaterialTheme.typography.titleMedium,
                        color = AppressoTheme.colores.primario,
                    )
                    estado.medios.forEach { medio ->
                        val habilitado = estado.puedeElegirMedio
                        val seleccionado = estado.medio == medio
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (seleccionado) AppressoTheme.colores.superficieSuave else AppressoTheme.colores.superficie)
                                .selectable(
                                    selected = seleccionado,
                                    enabled = habilitado,
                                    role = Role.RadioButton,
                                    onClick = { onSeleccionarMedio(medio) },
                                )
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = seleccionado, onClick = null, enabled = habilitado)
                            Text(
                                text = etiquetaDe(medio),
                                style = MaterialTheme.typography.bodyLarge,
                                color = AppressoTheme.colores.texto,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                    }
                }

                if (estado.mostrarQr) {
                    SeccionQrTransferencia(estado = estado.qr, onReintentar = onReintentarQr)
                }

                estado.error?.let {
                    val mensaje = when {
                        estado.totalPendiente == null && it == ErrorPago.SinConexion -> stringResource(R.string.error_sin_conexion)
                        estado.totalPendiente == null && it == ErrorPago.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
                        else -> textoDe(it)
                    }
                    Text(mensaje, color = AppressoTheme.colores.error, style = MaterialTheme.typography.bodyMedium)
                    OutlinedButton(onClick = onActualizar, enabled = !estado.cargandoComanda && !estado.procesando) {
                        Text(stringResource(R.string.comanda_consultar_estado))
                    }
                }
            }
        }

        if (pagado != null) {
            Button(
                onClick = onVolver,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
            ) {
                Text(stringResource(R.string.pago_listo))
            }
        } else {
            Button(
                onClick = onConfirmar,
                enabled = estado.puedeConfirmar,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
            ) {
                val texto = when {
                    estado.procesando -> R.string.pago_confirmando
                    estado.totalPendiente != null -> R.string.pago_reintentar_confirmacion
                    else -> R.string.pago_confirmar
                }
                Text(stringResource(texto))
            }
            OutlinedButton(
                onClick = onVolver,
                enabled = !estado.procesando,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.pago_volver))
            }
        }
    }
}
