package com.appresso.app.ui.caja

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.R
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MovimientoPendiente
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.ui.PantallaProvisional
import com.appresso.app.ui.theme.Espresso
import com.appresso.app.ui.theme.Ink

/**
 * Sección «Solicitudes de retiro» del cajero (6.3.2): pide un retiro de efectivo al administrador
 * con valor y motivo. Usa el mismo formulario de «Caja» ([MovimientoScreen]), así un envío sin
 * respuesta clara se reintenta sin crear dos solicitudes.
 */
@Composable
fun SolicitudesRetiroRoute(
    token: String,
    cajaRepositorio: CajaRepository,
    solicitudPendiente: MovimientoPendiente,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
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

    PantallaProvisional(titulo = stringResource(R.string.opcion_solicitudes_retiro), modifier = modifier) {
        Text(
            text = stringResource(R.string.solicitudes_instruccion_cajero),
            style = MaterialTheme.typography.bodyLarge,
            color = Ink,
        )
        Button(
            onClick = {
                formulario.abrir()
                enFormulario = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Espresso),
        ) {
            Text(stringResource(R.string.solicitud_nueva))
        }
        OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.caja_volver))
        }
    }
}
