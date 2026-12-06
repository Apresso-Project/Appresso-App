package com.appresso.app.ui.mispuntos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.R

/**
 * Conecta [MisPuntosScreen] con su [MisPuntosViewModel]. El saldo se pide cada vez que la pantalla
 * vuelve a primer plano (al abrirla, al volver de otra app), así nunca se queda viejo.
 */
@Composable
fun MisPuntosRoute(
    viewModel: MisPuntosViewModel,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()

    LifecycleResumeEffect(viewModel) {
        viewModel.cargar()
        onPauseOrDispose { }
    }

    MisPuntosScreen(
        estado = estado,
        error = estado.error?.let { textoDe(it) },
        onActualizar = viewModel::cargar,
        onVolver = onVolver,
        modifier = modifier,
    )
}

@Composable
private fun textoDe(error: ErrorMisPuntos): String = when (error) {
    ErrorMisPuntos.SinRegistro -> stringResource(R.string.mis_puntos_sin_registro)
    is ErrorMisPuntos.SinPermiso -> error.mensaje ?: stringResource(R.string.error_prohibido)
    ErrorMisPuntos.SinConexion -> stringResource(R.string.login_error_no_connection)
    ErrorMisPuntos.ErrorDelServidor -> stringResource(R.string.login_error_server)
}
