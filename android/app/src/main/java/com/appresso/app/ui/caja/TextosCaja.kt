package com.appresso.app.ui.caja

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.appresso.app.R

/** [esMotivo]: en la solicitud de retiro el campo de texto se llama «Motivo». */
@Composable
internal fun textoDe(error: ErrorCampoMovimiento, esMotivo: Boolean = false): String = when (error) {
    ErrorCampoMovimiento.Obligatorio -> stringResource(R.string.caja_error_obligatorio)
    ErrorCampoMovimiento.ValorInvalido -> stringResource(R.string.caja_error_valor)
    ErrorCampoMovimiento.ValorNoPositivo -> stringResource(R.string.caja_error_valor_positivo)
    ErrorCampoMovimiento.FechaFutura -> stringResource(R.string.caja_error_fecha_futura)
    ErrorCampoMovimiento.ConceptoLargo -> stringResource(
        if (esMotivo) R.string.solicitud_error_motivo_largo else R.string.caja_error_concepto_largo,
        MovimientoViewModel.MAX_CONCEPTO,
    )
    is ErrorCampoMovimiento.Servidor -> error.mensaje
}

@Composable
internal fun textoDe(error: ErrorMovimiento): String = when (error) {
    ErrorMovimiento.SinConexion -> stringResource(R.string.caja_error_sin_conexion)
    ErrorMovimiento.ErrorDelServidor -> stringResource(R.string.caja_error_servidor)
    ErrorMovimiento.ErrorAlmacen -> stringResource(R.string.caja_error_almacen)
    is ErrorMovimiento.Rechazado -> error.mensajeServidor ?: stringResource(R.string.caja_error_rechazado)
}
