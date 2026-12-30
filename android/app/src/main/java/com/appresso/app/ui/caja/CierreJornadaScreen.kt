package com.appresso.app.ui.caja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.caja.CierreJornada
import com.appresso.app.data.caja.ResumenJornada
import com.appresso.app.data.caja.TotalesMedio
import com.appresso.app.ui.componentes.MarcoSeccion
import com.appresso.app.ui.componentes.TarjetaSeccion
import com.appresso.app.ui.login.CampoTexto
import com.appresso.app.ui.pagos.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme
import java.math.BigDecimal
import java.time.Instant

// `fechaHora` es la de SolicitudesRetiroScreen (6.3.2): las pantallas de caja muestran las fechas igual.

/**
 * Cierre de la jornada de caja (6.5.1): totales por medio de pago, base (y retiro del administrador)
 * y confirmación explícita. Sin lógica: todo viene de [CierreJornadaViewModel].
 */
@Composable
fun CierreJornadaScreen(
    estado: CierreUiState,
    onBaseChange: (String) -> Unit,
    onRetiroChange: (String) -> Unit,
    onCerrar: () -> Unit,
    onConfirmar: () -> Unit,
    onCancelarConfirmacion: () -> Unit,
    onReintentar: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    /** Abre las solicitudes de retiro (6.3.2). Solo para el cajero; null si no aplica. */
    onSolicitarRetiro: (() -> Unit)? = null,
) {
    MarcoSeccion(titulo = stringResource(R.string.cierre_titulo), modifier = modifier) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cerrado = estado.cerrado
            if (cerrado != null) {
                Cerrado(cerrado, estado.puedeRetirar, onVolver, onSolicitarRetiro)
                return@Column
            }
            when (val carga = estado.carga) {
                CargaJornada.Cargando -> Text(
                    stringResource(R.string.cierre_cargando),
                    style = MaterialTheme.typography.bodyLarge,
                    color = AppressoTheme.colores.textoSecundario,
                )
                CargaJornada.NoDisponible -> {
                    Text(stringResource(R.string.cierre_error_carga), style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.error)
                    TextButton(onClick = onReintentar) { Text(stringResource(R.string.cierre_reintentar)) }
                }
                CargaJornada.SinJornada -> {
                    ErrorGeneral(estado)
                    Text(stringResource(R.string.cierre_sin_jornada), style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.texto)
                }
                is CargaJornada.Abierta -> {
                    Totales(carga.resumen)
                    Formulario(estado, onBaseChange, onRetiroChange, onSolicitarRetiro)
                    Button(
                        onClick = onCerrar,
                        enabled = !estado.enviando,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
                    ) {
                        Text(stringResource(if (estado.enviando) R.string.cierre_cerrando else R.string.cierre_boton))
                    }
                }
            }
            OutlinedButton(onClick = onVolver, enabled = !estado.enviando, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cierre_volver))
            }
        }
    }

    estado.porConfirmar?.let { c ->
        AlertDialog(
            onDismissRequest = onCancelarConfirmacion,
            title = { Text(stringResource(R.string.cierre_confirmar_titulo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.cierre_confirmar_base, formatoPesos(c.base)))
                    if (c.retiro.signum() > 0) {
                        Text(stringResource(R.string.cierre_confirmar_retiro, formatoPesos(c.retiro)))
                    }
                    Text(stringResource(R.string.cierre_confirmar_queda, formatoPesos(c.quedaEnCaja)))
                    Text(stringResource(R.string.cierre_confirmar_aviso), color = AppressoTheme.colores.textoSecundario)
                }
            },
            confirmButton = {
                TextButton(onClick = onConfirmar) { Text(stringResource(R.string.cierre_confirmar_si)) }
            },
            dismissButton = {
                TextButton(onClick = onCancelarConfirmacion) { Text(stringResource(R.string.cierre_cancelar)) }
            },
        )
    }
}

@Composable
private fun Totales(resumen: ResumenJornada) {
    Text(
        stringResource(R.string.cierre_abierta_desde, fechaHora(resumen.fechaApertura), resumen.abiertaPor),
        style = MaterialTheme.typography.bodyMedium,
        color = AppressoTheme.colores.textoSecundario,
    )
    TarjetaTotales(stringResource(R.string.cierre_efectivo), resumen.efectivo)
    TarjetaTotales(stringResource(R.string.cierre_transferencias), resumen.transferencias)
    TarjetaSeccion(color = AppressoTheme.colores.superficieSuave) {
        Text(stringResource(R.string.cierre_disponible), style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
        Text(formatoPesos(resumen.efectivoDisponible), style = MaterialTheme.typography.headlineMedium, color = AppressoTheme.colores.primario)
    }
}

@Composable
private fun TarjetaTotales(titulo: String, totales: TotalesMedio) {
    TarjetaSeccion {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
        Fila(stringResource(R.string.cierre_saldo_inicial), totales.saldoInicial)
        Fila(stringResource(R.string.cierre_ingresos), totales.ingresos, signo = "+ ")
        Fila(stringResource(R.string.cierre_egresos), totales.egresos, signo = "− ")
        Fila(stringResource(R.string.cierre_saldo_final), totales.saldoFinal, destacado = true)
    }
}

@Composable
private fun Fila(etiqueta: String, valor: BigDecimal, signo: String = "", destacado: Boolean = false) {
    val peso = if (destacado) FontWeight.Bold else FontWeight.Normal
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(etiqueta, style = MaterialTheme.typography.bodyLarge, color = if (destacado) AppressoTheme.colores.texto else AppressoTheme.colores.textoSecundario, fontWeight = peso)
        Text(signo + formatoPesos(valor), style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.texto, fontWeight = peso)
    }
}

@Composable
private fun Formulario(
    estado: CierreUiState,
    onBaseChange: (String) -> Unit,
    onRetiroChange: (String) -> Unit,
    onSolicitarRetiro: (() -> Unit)?,
) {
    CampoTexto(
        etiqueta = stringResource(R.string.cierre_base),
        placeholder = stringResource(R.string.cierre_base_ejemplo),
        valor = estado.base,
        onValorChange = onBaseChange,
        teclado = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = if (estado.puedeRetirar) ImeAction.Next else ImeAction.Done,
        ),
        soloLectura = !estado.editable,
        error = estado.errores[CampoCierre.BASE]?.let { textoDe(it) },
    )
    if (estado.puedeRetirar) {
        CampoTexto(
            etiqueta = stringResource(R.string.cierre_retiro),
            placeholder = stringResource(R.string.cierre_retiro_ejemplo),
            valor = estado.retiro,
            onValorChange = onRetiroChange,
            teclado = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            soloLectura = !estado.editable,
            error = estado.errores[CampoCierre.RETIRO]?.let { textoDe(it) },
        )
    } else {
        Text(stringResource(R.string.cierre_nota_cajero), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.textoSecundario)
        if (onSolicitarRetiro != null) {
            TextButton(onClick = onSolicitarRetiro, enabled = estado.editable) {
                Text(stringResource(R.string.cierre_solicitar_retiro))
            }
        }
    }
    ErrorGeneral(estado)
}

@Composable
private fun ErrorGeneral(estado: CierreUiState) {
    estado.error?.let { Text(textoDe(it), color = AppressoTheme.colores.error, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Cerrado(
    cierre: CierreJornada,
    puedeRetirar: Boolean,
    onVolver: () -> Unit,
    onSolicitarRetiro: (() -> Unit)?,
) {
    Text(stringResource(R.string.cierre_listo_titulo), style = MaterialTheme.typography.titleLarge, color = AppressoTheme.colores.exito)
    Text(
        stringResource(R.string.cierre_listo_por, cierre.cerradaPor, fechaHora(cierre.fechaCierre)),
        style = MaterialTheme.typography.bodyMedium,
        color = AppressoTheme.colores.textoSecundario,
    )
    TarjetaTotales(stringResource(R.string.cierre_efectivo), cierre.efectivo)
    TarjetaTotales(stringResource(R.string.cierre_transferencias), cierre.transferencias)
    TarjetaSeccion(color = AppressoTheme.colores.superficieSuave) {
        Text(stringResource(R.string.cierre_listo_base, formatoPesos(cierre.base)), color = AppressoTheme.colores.texto)
        if (cierre.retiro.signum() > 0) {
            Text(stringResource(R.string.cierre_listo_retiro, formatoPesos(cierre.retiro)), color = AppressoTheme.colores.texto)
        }
    }
    if (cierre.excedenteEnCaja.signum() > 0) {
        Text(
            stringResource(
                if (puedeRetirar) R.string.cierre_listo_excedente_admin else R.string.cierre_listo_excedente_cajero,
                formatoPesos(cierre.excedenteEnCaja),
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = AppressoTheme.colores.texto,
        )
        if (!puedeRetirar && onSolicitarRetiro != null) {
            OutlinedButton(onClick = onSolicitarRetiro, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cierre_solicitar_retiro))
            }
        }
    }
    Button(
        onClick = onVolver,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
    ) {
        Text(stringResource(R.string.cierre_listo))
    }
}

@Composable
private fun textoDe(error: ErrorCampoCierre): String = when (error) {
    ErrorCampoCierre.Obligatorio -> stringResource(R.string.cierre_error_obligatorio)
    ErrorCampoCierre.ValorInvalido -> stringResource(R.string.cierre_error_valor)
    ErrorCampoCierre.Negativo -> stringResource(R.string.cierre_error_negativo)
    ErrorCampoCierre.SuperaDisponible -> stringResource(R.string.cierre_error_supera)
    is ErrorCampoCierre.Servidor -> error.mensaje
}

@Composable
private fun textoDe(error: ErrorCierre): String = when (error) {
    ErrorCierre.SinConexion -> stringResource(R.string.cierre_error_sin_conexion)
    ErrorCierre.ErrorDelServidor -> stringResource(R.string.cierre_error_servidor)
    is ErrorCierre.Rechazado -> error.mensajeServidor ?: stringResource(R.string.cierre_error_rechazado)
}

private val RESUMEN_EJEMPLO = ResumenJornada(
    jornadaId = 7,
    fechaApertura = Instant.parse("2026-12-14T12:00:00Z"),
    abiertaPor = "Ana Cajera",
    efectivo = TotalesMedio(BigDecimal("50000"), BigDecimal("320000"), BigDecimal("20000"), BigDecimal("350000")),
    transferencias = TotalesMedio(BigDecimal("80000"), BigDecimal("145000"), BigDecimal.ZERO, BigDecimal("225000")),
    efectivoDisponible = BigDecimal("350000"),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CierreAdministradorPreview() {
    AppressoTheme {
        CierreJornadaScreen(
            estado = CierreUiState(
                puedeRetirar = true,
                carga = CargaJornada.Abierta(RESUMEN_EJEMPLO),
                base = "50000",
                retiro = "400000",
                errores = mapOf(
                    CampoCierre.BASE to ErrorCampoCierre.SuperaDisponible,
                    CampoCierre.RETIRO to ErrorCampoCierre.SuperaDisponible,
                ),
            ),
            onBaseChange = {}, onRetiroChange = {}, onCerrar = {}, onConfirmar = {},
            onCancelarConfirmacion = {}, onReintentar = {}, onVolver = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CierreCajeroConfirmacionPreview() {
    AppressoTheme {
        CierreJornadaScreen(
            estado = CierreUiState(
                puedeRetirar = false,
                carga = CargaJornada.Abierta(RESUMEN_EJEMPLO),
                base = "50000",
                porConfirmar = ConfirmacionCierre(BigDecimal("50000"), BigDecimal.ZERO, BigDecimal("350000")),
            ),
            onBaseChange = {}, onRetiroChange = {}, onCerrar = {}, onConfirmar = {},
            onCancelarConfirmacion = {}, onReintentar = {}, onVolver = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 900)
@Composable
private fun CierreListoPreview() {
    AppressoTheme {
        CierreJornadaScreen(
            estado = CierreUiState(
                puedeRetirar = false,
                cerrado = CierreJornada(
                    jornadaId = 7,
                    fechaCierre = Instant.parse("2026-12-15T03:30:00Z"),
                    cerradaPor = "Ana Cajera",
                    efectivo = RESUMEN_EJEMPLO.efectivo,
                    transferencias = RESUMEN_EJEMPLO.transferencias,
                    base = BigDecimal("50000"),
                    retiro = BigDecimal.ZERO,
                    excedenteEnCaja = BigDecimal("300000"),
                ),
            ),
            onBaseChange = {}, onRetiroChange = {}, onCerrar = {}, onConfirmar = {},
            onCancelarConfirmacion = {}, onReintentar = {}, onVolver = {},
        )
    }
}
