package com.appresso.app.ui.caja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.R
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MovimientoPendiente
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.ui.componentes.MarcoSeccion
import com.appresso.app.ui.componentes.TarjetaSeccion
import com.appresso.app.ui.pagos.formatoPesos
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Sección «Caja» del administrador: saldo en efectivo, registro de ingresos y retiros directos de
 * efectivo (6.3.1) e historial de movimientos con su trazabilidad (6.3.2). Quien
 * la muestra comprueba antes el permiso (ver `AppressoRaiz`); los demás roles no llegan aquí.
 */
@Composable
fun CajaRoute(
    token: String,
    repositorio: CajaRepository,
    ingresoPendiente: MovimientoPendiente,
    retiroPendiente: MovimientoPendiente,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    /** Abre el cierre de la jornada (6.5.1); null si el rol no puede cerrar. */
    onCerrarJornada: (() -> Unit)? = null,
) {
    var abierto by rememberSaveable(token) { mutableStateOf<TipoMovimiento?>(null) }
    var enHistorial by rememberSaveable(token) { mutableStateOf(false) }
    // Los formularios siguen a la sesión. Los intentos pendientes siguen a la cuenta.
    val ingreso: MovimientoViewModel = viewModel(
        key = "caja-ingreso-$token",
        factory = MovimientoViewModel.factory(TipoMovimiento.INGRESO, repositorio, ingresoPendiente),
    )
    val retiro: MovimientoViewModel = viewModel(
        key = "caja-retiro-$token",
        factory = MovimientoViewModel.factory(TipoMovimiento.RETIRO, repositorio, retiroPendiente),
    )

    if (enHistorial) {
        val historial: HistorialCajaViewModel = viewModel(
            key = "caja-historial-$token",
            factory = HistorialCajaViewModel.factory(repositorio),
        )
        val estado by historial.estado.collectAsStateWithLifecycle()
        BackHandler { enHistorial = false }
        // Al entrar y al volver a la app: los movimientos nuevos aparecen arriba.
        LifecycleStartEffect(historial) {
            historial.cargar()
            onStopOrDispose { }
        }
        HistorialCajaScreen(
            estado = estado,
            onCargarMas = historial::cargarMas,
            onReintentar = historial::cargar,
            onSeleccionar = historial::seleccionar,
            onCerrarDetalle = historial::cerrarDetalle,
            onVolver = { enHistorial = false },
            modifier = modifier,
        )
        return
    }

    val tipo = abierto
    if (tipo != null) {
        val viewModel = if (tipo == TipoMovimiento.INGRESO) ingreso else retiro
        val estado by viewModel.estado.collectAsStateWithLifecycle()
        // Mientras se envía no se puede salir: así no se pierde de vista el resultado.
        BackHandler { if (!estado.enviando) abierto = null }
        MovimientoScreen(
            estado = estado,
            onValorChange = viewModel::onValorChange,
            onFechaChange = viewModel::onFechaChange,
            onConceptoChange = viewModel::onConceptoChange,
            onRegistrar = viewModel::registrar,
            onConfirmar = viewModel::confirmar,
            onCancelarConfirmacion = viewModel::cancelarConfirmacion,
            onVolver = { abierto = null },
            modifier = modifier,
        )
        return
    }

    val saldo: SaldoViewModel = viewModel(key = "caja-saldo-$token", factory = SaldoViewModel.factory(repositorio))
    val estadoSaldo by saldo.estado.collectAsStateWithLifecycle()
    // Al entrar, al volver de un formulario y al regresar a la app.
    LifecycleStartEffect(saldo) {
        saldo.cargar()
        onStopOrDispose { }
    }

    MarcoSeccion(titulo = stringResource(R.string.opcion_caja), modifier = modifier) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TarjetaSeccion(color = AppressoTheme.colores.superficieSuave) {
                SaldoEfectivo(estadoSaldo, onReintentar = saldo::cargar)
            }
            if (onCerrarJornada != null) {
                OutlinedButton(onClick = onCerrarJornada, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.cierre_abrir))
                }
            }
            Text(
                text = stringResource(R.string.caja_instruccion),
                style = MaterialTheme.typography.bodyLarge,
                color = AppressoTheme.colores.texto,
            )
            Button(
                onClick = {
                    ingreso.abrir()
                    abierto = TipoMovimiento.INGRESO
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
            ) {
                Text(stringResource(R.string.caja_ingreso))
            }
            Button(
                onClick = {
                    retiro.abrir()
                    abierto = TipoMovimiento.RETIRO
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
            ) {
                Text(stringResource(R.string.caja_retiro))
            }
            OutlinedButton(onClick = { enHistorial = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.historial_abrir))
            }
            OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.caja_volver))
            }
        }
    }
}

@Composable
private fun SaldoEfectivo(estado: SaldoUiState, onReintentar: () -> Unit) {
    Text(stringResource(R.string.caja_saldo), style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.texto)
    when (estado) {
        SaldoUiState.Cargando -> Text(
            text = stringResource(R.string.caja_saldo_cargando),
            style = MaterialTheme.typography.headlineMedium,
            color = AppressoTheme.colores.textoSecundario,
        )
        is SaldoUiState.Disponible -> Text(
            text = formatoPesos(estado.efectivo),
            style = MaterialTheme.typography.headlineMedium,
            color = AppressoTheme.colores.primario,
        )
        SaldoUiState.NoDisponible -> {
            Text(stringResource(R.string.caja_saldo_error), style = MaterialTheme.typography.bodyMedium, color = AppressoTheme.colores.error)
            TextButton(onClick = onReintentar) { Text(stringResource(R.string.caja_reintentar)) }
        }
    }
}
