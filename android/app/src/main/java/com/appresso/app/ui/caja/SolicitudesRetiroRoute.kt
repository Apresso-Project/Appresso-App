package com.appresso.app.ui.caja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.R
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MovimientoPendiente
import com.appresso.app.data.caja.SolicitudesRetiroRepository
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.theme.AppressoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val INTERVALO_ACTUALIZACION_CAJERO_MS = 5_000L

/**
 * Sección «Solicitudes de retiro» (6.3.2).
 *
 * - **Administrador** ([puedeDecidir]): las pendientes de todos los cajeros, la más antigua arriba,
 *   con «Aprobar» y «Rechazar» (RF-36), y debajo las resueltas.
 * - **Cajero**: pide un retiro con valor y motivo (RF-34) y ve el estado de las suyas. Usa el mismo
 *   formulario de «Caja» ([MovimientoScreen]), así un envío sin respuesta clara se reintenta sin
 *   crear dos solicitudes. [solicitudPendiente] es null para el administrador.
 *
 * La lista se vuelve a pedir al entrar, al volver a la app, al volver del formulario y cuando llega
 * un aviso push con la sección abierta ([avisosPush]). Para el cajero se actualiza periódicamente
 * mientras la lista está visible.
 */
@Composable
fun SolicitudesRetiroRoute(
    token: String,
    puedeDecidir: Boolean,
    cajaRepositorio: CajaRepository,
    solicitudesRepositorio: SolicitudesRetiroRepository,
    solicitudPendiente: MovimientoPendiente?,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    avisosPush: Flow<*> = emptyFlow<Unit>(),
) {
    val lista: SolicitudesRetiroViewModel = viewModel(
        key = "solicitudes-retiro-$token",
        factory = SolicitudesRetiroViewModel.factory(solicitudesRepositorio),
    )
    LaunchedEffect(lista, avisosPush) { avisosPush.collect { lista.cargar() } }
    if (solicitudPendiente == null) {
        ListaConMarco(lista, puedeDecidir, onVolver, modifier)
        return
    }

    var enFormulario by rememberSaveable(token) { mutableStateOf(false) }
    val formulario: MovimientoViewModel = viewModel(
        key = "solicitud-retiro-$token",
        factory = MovimientoViewModel.factory(TipoMovimiento.SOLICITUD_RETIRO, cajaRepositorio, solicitudPendiente),
    )

    if (enFormulario) {
        val estado by formulario.estado.collectAsStateWithLifecycle()
        // Mientras se envía no se puede salir: así no se pierde de vista el resultado.
        BackHandler { if (!estado.enviando) enFormulario = false }
        MovimientoScreen(
            estado = estado,
            onValorChange = formulario::onValorChange,
            onFechaChange = formulario::onFechaChange,
            onConceptoChange = formulario::onConceptoChange,
            onRegistrar = formulario::registrar,
            onConfirmar = formulario::confirmar,
            onCancelarConfirmacion = formulario::cancelarConfirmacion,
            onVolver = { enFormulario = false },
            modifier = modifier,
        )
        return
    }

    ListaConMarco(lista, puedeDecidir, onVolver, modifier) {
        Text(
            text = stringResource(R.string.solicitudes_instruccion_cajero),
            style = MaterialTheme.typography.bodyLarge,
            color = AppressoTheme.colores.texto,
        )
        Button(
            onClick = {
                formulario.abrir()
                enFormulario = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
        ) {
            Text(stringResource(R.string.solicitud_nueva))
        }
    }
}

@Composable
private fun ListaConMarco(
    lista: SolicitudesRetiroViewModel,
    puedeDecidir: Boolean,
    onVolver: () -> Unit,
    modifier: Modifier,
    encabezado: @Composable () -> Unit = {},
) {
    val estado by lista.estado.collectAsStateWithLifecycle()
    val ambito = rememberCoroutineScope()
    LifecycleStartEffect(lista, puedeDecidir) {
        lista.cargar()
        val actualizacion = if (puedeDecidir) null else ambito.launch {
            while (isActive) {
                delay(INTERVALO_ACTUALIZACION_CAJERO_MS)
                lista.recargarEnSilencio()
            }
        }
        onStopOrDispose { actualizacion?.cancel() }
    }
    PantallaProvisional(titulo = stringResource(R.string.opcion_solicitudes_retiro), modifier = modifier) {
        encabezado()
        ListaSolicitudesRetiro(
            estado = estado,
            puedeDecidir = puedeDecidir,
            onAprobar = { lista.pedirDecision(it, aprobar = true) },
            onRechazar = { lista.pedirDecision(it, aprobar = false) },
            onConfirmarDecision = lista::confirmarDecision,
            onCancelarDecision = lista::cancelarDecision,
            onReintentar = lista::cargar,
            onDescartarAviso = lista::descartarAviso,
            modifier = Modifier.weight(1f),
        )
        OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.caja_volver))
        }
    }
}
