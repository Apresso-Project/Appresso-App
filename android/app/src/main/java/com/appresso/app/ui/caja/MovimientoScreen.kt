package com.appresso.app.ui.caja

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.caja.MovimientoCaja
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.login.CampoTexto
import com.appresso.app.ui.pagos.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme
import com.appresso.app.ui.theme.Error
import com.appresso.app.ui.theme.Espresso
import com.appresso.app.ui.theme.Ink
import com.appresso.app.ui.theme.Muted
import com.appresso.app.ui.theme.Success
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Los textos que cambian según lo que registra el formulario. */
private data class TextosFormulario(
    val titulo: Int,
    val boton: Int,
    val confirmar: Int,
    val aviso: Int,
    val confirmarSi: Int,
    val registrado: Int,
    val campoTexto: Int,
    val ejemploTexto: Int,
    val registradoPor: Int,
)

private fun textosDe(tipo: TipoMovimiento) = when (tipo) {
    TipoMovimiento.INGRESO -> TextosFormulario(
        R.string.caja_ingreso, R.string.caja_ingreso, R.string.caja_confirmar_ingreso, R.string.caja_confirmar_aviso,
        R.string.caja_confirmar_si, R.string.caja_ingreso_registrado, R.string.caja_concepto,
        R.string.caja_concepto_ejemplo_ingreso, R.string.caja_registrado_por,
    )
    TipoMovimiento.RETIRO -> TextosFormulario(
        R.string.caja_retiro, R.string.caja_retiro, R.string.caja_confirmar_retiro, R.string.caja_confirmar_aviso,
        R.string.caja_confirmar_si, R.string.caja_retiro_registrado, R.string.caja_concepto,
        R.string.caja_concepto_ejemplo_retiro, R.string.caja_registrado_por,
    )
    TipoMovimiento.SOLICITUD_RETIRO -> TextosFormulario(
        R.string.solicitud_nueva, R.string.solicitud_enviar, R.string.solicitud_confirmar,
        R.string.solicitud_confirmar_aviso, R.string.solicitud_confirmar_si, R.string.solicitud_enviada,
        R.string.solicitud_motivo, R.string.solicitud_motivo_ejemplo, R.string.solicitud_enviada_por,
    )
}

/**
 * Formulario de ingreso o de retiro directo de efectivo (6.3.1), o de solicitud de retiro del cajero
 * (6.3.2), con cada error debajo de su campo. Sin lógica: todo viene de [MovimientoViewModel].
 */
@Composable
fun MovimientoScreen(
    estado: MovimientoUiState,
    onValorChange: (String) -> Unit,
    onFechaChange: (LocalDate) -> Unit,
    onConceptoChange: (String) -> Unit,
    onRegistrar: () -> Unit,
    onConfirmar: () -> Unit,
    onCancelarConfirmacion: () -> Unit,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val textos = textosDe(estado.tipo)
    PantallaProvisional(
        titulo = stringResource(textos.titulo),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val registrado = estado.registrado
            if (registrado != null) {
                Registrado(registrado, textos, onVolver)
            } else {
                Formulario(estado, onValorChange, onFechaChange, onConceptoChange)
                Button(
                    onClick = onRegistrar,
                    enabled = !estado.enviando,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Espresso),
                ) {
                    val texto = when {
                        estado.enviando -> R.string.caja_registrando
                        estado.pendiente -> R.string.caja_reintentar
                        else -> textos.boton
                    }
                    Text(stringResource(texto))
                }
                OutlinedButton(onClick = onVolver, enabled = !estado.enviando, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.caja_volver))
                }
            }
        }
    }

    estado.valorPorConfirmar?.let { valor ->
        AlertDialog(
            onDismissRequest = onCancelarConfirmacion,
            title = { Text(stringResource(textos.confirmar, formatoPesos(valor))) },
            text = { Text(stringResource(textos.aviso)) },
            confirmButton = {
                TextButton(onClick = onConfirmar) { Text(stringResource(textos.confirmarSi)) }
            },
            dismissButton = {
                TextButton(onClick = onCancelarConfirmacion) { Text(stringResource(R.string.caja_cancelar)) }
            },
        )
    }
}

@Composable
private fun Formulario(
    estado: MovimientoUiState,
    onValorChange: (String) -> Unit,
    onFechaChange: (LocalDate) -> Unit,
    onConceptoChange: (String) -> Unit,
) {
    var eligiendoFecha by rememberSaveable { mutableStateOf(false) }
    val textos = textosDe(estado.tipo)
    val esMotivo = estado.tipo == TipoMovimiento.SOLICITUD_RETIRO

    CampoTexto(
        etiqueta = stringResource(R.string.caja_valor),
        placeholder = stringResource(R.string.caja_valor_ejemplo),
        valor = estado.valor,
        onValorChange = onValorChange,
        teclado = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
        soloLectura = !estado.editable,
        error = estado.errores[CampoMovimiento.VALOR]?.let { textoDe(it, esMotivo) },
    )
    if (estado.tipo == TipoMovimiento.INGRESO) {
        CampoTexto(
            etiqueta = stringResource(R.string.caja_fecha),
            placeholder = "",
            valor = estado.fecha.format(FORMATO_FECHA),
            onValorChange = {},
            teclado = KeyboardOptions.Default,
            soloLectura = true,
            error = estado.errores[CampoMovimiento.FECHA]?.let { textoDe(it) },
            trailing = {
                TextButton(onClick = { eligiendoFecha = true }, enabled = estado.editable) {
                    Text(stringResource(R.string.caja_fecha_cambiar))
                }
            },
        )
    }
    CampoTexto(
        etiqueta = stringResource(textos.campoTexto),
        placeholder = stringResource(textos.ejemploTexto),
        valor = estado.concepto,
        onValorChange = onConceptoChange,
        teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        soloLectura = !estado.editable,
        error = estado.errores[CampoMovimiento.CONCEPTO]?.let { textoDe(it, esMotivo) },
    )
    val error = estado.error
    if (error != null) {
        Text(textoDe(error), color = Error, style = MaterialTheme.typography.bodyMedium)
    } else if (estado.pendiente && !estado.enviando) {
        Text(stringResource(R.string.caja_pendiente), color = Muted, style = MaterialTheme.typography.bodyMedium)
    }

    if (eligiendoFecha) {
        SelectorFecha(
            inicial = estado.fecha,
            onElegir = {
                onFechaChange(it)
                eligiendoFecha = false
            },
            onCerrar = { eligiendoFecha = false },
        )
    }
}

/** Calendario sin días futuros. Material trabaja con la medianoche UTC del día elegido. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectorFecha(inicial: LocalDate, onElegir: (LocalDate) -> Unit, onCerrar: () -> Unit) {
    val hoy = remember { LocalDate.now() }
    val calendario = rememberDatePickerState(
        initialSelectedDateMillis = inicial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = remember(hoy) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = !diaDe(utcTimeMillis).isAfter(hoy)
                override fun isSelectableYear(year: Int) = year <= hoy.year
            }
        },
    )
    val elegida = calendario.selectedDateMillis
    DatePickerDialog(
        onDismissRequest = onCerrar,
        confirmButton = {
            TextButton(onClick = { elegida?.let { onElegir(diaDe(it)) } }, enabled = elegida != null) {
                Text(stringResource(R.string.caja_fecha_elegir))
            }
        },
        dismissButton = { TextButton(onClick = onCerrar) { Text(stringResource(R.string.caja_cancelar)) } },
    ) {
        DatePicker(state = calendario)
    }
}

private fun diaDe(milisUtc: Long): LocalDate = Instant.ofEpochMilli(milisUtc).atZone(ZoneOffset.UTC).toLocalDate()

@Composable
private fun Registrado(movimiento: MovimientoCaja, textos: TextosFormulario, onVolver: () -> Unit) {
    Text(
        text = stringResource(textos.registrado),
        style = MaterialTheme.typography.titleLarge,
        color = Success,
    )
    Text(formatoPesos(movimiento.valor), style = MaterialTheme.typography.headlineSmall, color = Espresso)
    Text(movimiento.concepto, style = MaterialTheme.typography.bodyLarge, color = Ink)
    Text(
        text = stringResource(textos.registradoPor, movimiento.registradoPor),
        style = MaterialTheme.typography.bodyMedium,
        color = Muted,
    )
    Button(
        onClick = onVolver,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Espresso),
    ) {
        Text(stringResource(R.string.caja_listo))
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun IngresoConErroresPreview() {
    AppressoTheme {
        MovimientoScreen(
            estado = MovimientoUiState(
                tipo = TipoMovimiento.INGRESO,
                fecha = LocalDate.of(2026, 12, 3),
                valor = "0",
                errores = mapOf(
                    CampoMovimiento.VALOR to ErrorCampoMovimiento.ValorNoPositivo,
                    CampoMovimiento.CONCEPTO to ErrorCampoMovimiento.Obligatorio,
                ),
            ),
            onValorChange = {},
            onFechaChange = {},
            onConceptoChange = {},
            onRegistrar = {},
            onConfirmar = {},
            onCancelarConfirmacion = {},
            onVolver = {},
        )
    }
}
