package com.appresso.app.ui.caja

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.data.caja.CierreJornadaRepository

/**
 * Cierre de la jornada de caja (6.5.1). La usan el cajero (al entrar a «Caja») y el administrador
 * (desde su sección «Caja»). [puedeRetirar]: solo el administrador retira el excedente al cerrar.
 * Cada visita empieza de nuevo (la clave cambia) para mostrar los totales del momento.
 */
@Composable
fun CierreJornadaRoute(
    token: String,
    /** Cambia en cada visita, para que el cierre anterior no reaparezca al volver a entrar. */
    visita: String,
    puedeRetirar: Boolean,
    repositorio: CierreJornadaRepository,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    /** Abre las solicitudes de retiro (6.3.2). Solo para el cajero; null si no aplica. */
    onSolicitarRetiro: (() -> Unit)? = null,
) {
    val viewModel: CierreJornadaViewModel = viewModel(
        key = "caja-cierre-$token-$visita",
        factory = CierreJornadaViewModel.factory(repositorio, puedeRetirar),
    )
    val estado by viewModel.estado.collectAsStateWithLifecycle()
    // Mientras se envía no se puede salir: así no se pierde de vista el resultado.
    BackHandler { if (!estado.enviando) onVolver() }
    CierreJornadaScreen(
        estado = estado,
        onBaseChange = viewModel::onBaseChange,
        onRetiroChange = viewModel::onRetiroChange,
        onCerrar = viewModel::cerrar,
        onConfirmar = viewModel::confirmar,
        onCancelarConfirmacion = viewModel::cancelarConfirmacion,
        onReintentar = viewModel::cargar,
        onVolver = onVolver,
        modifier = modifier,
        onSolicitarRetiro = onSolicitarRetiro,
    )
}
