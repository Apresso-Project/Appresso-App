package com.appresso.app.ui.recompensas

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.appresso.app.R
import com.appresso.app.data.recompensas.Nivel
import com.appresso.app.data.recompensas.TipoRecompensa
import com.appresso.app.ui.pagos.formatoPesos

@Composable
fun textoTipo(tipo: TipoRecompensa): String = stringResource(
    when (tipo) {
        TipoRecompensa.DESCUENTO_PORCENTAJE -> R.string.niv_tipo_porcentaje
        TipoRecompensa.DESCUENTO_VALOR -> R.string.niv_tipo_valor
        TipoRecompensa.PRODUCTO_GRATIS -> R.string.niv_tipo_producto
    },
)

/** «10 % de descuento», «$ 2.000 de descuento» o «Gratis: Galleta». */
@Composable
fun textoRecompensa(nivel: Nivel): String = when (nivel.tipo) {
    TipoRecompensa.DESCUENTO_PORCENTAJE ->
        stringResource(R.string.niv_recompensa_porcentaje, nivel.valor.stripTrailingZeros().toPlainString())
    TipoRecompensa.DESCUENTO_VALOR -> stringResource(R.string.niv_recompensa_valor, formatoPesos(nivel.valor))
    TipoRecompensa.PRODUCTO_GRATIS ->
        stringResource(R.string.niv_recompensa_producto, nivel.productoGratisNombre ?: "—")
}

@Composable
fun textoVigencia(nivel: Nivel): String? {
    val desde = nivel.vigenteDesde
    val hasta = nivel.vigenteHasta
    return when {
        desde != null && hasta != null -> stringResource(R.string.niv_vigencia_rango, desde, hasta)
        desde != null -> stringResource(R.string.niv_vigencia_desde, desde)
        hasta != null -> stringResource(R.string.niv_vigencia_hasta, hasta)
        else -> null
    }
}

@Composable
fun textoDe(error: ErrorCampoNivel): String = when (error) {
    ErrorCampoNivel.Obligatorio -> stringResource(R.string.niv_error_obligatorio)
    is ErrorCampoNivel.DemasiadoLargo -> stringResource(R.string.niv_error_largo, error.maximo)
    ErrorCampoNivel.NumeroInvalido -> stringResource(R.string.niv_error_numero)
    ErrorCampoNivel.PorcentajeFueraDeRango -> stringResource(R.string.niv_error_porcentaje)
    ErrorCampoNivel.DebeSerMayorQueCero -> stringResource(R.string.niv_error_mayor_cero)
    is ErrorCampoNivel.FueraDeRango -> stringResource(R.string.niv_error_rango, error.minimo, error.maximo)
    ErrorCampoNivel.CostoMayorQueUmbral -> stringResource(R.string.niv_error_costo_umbral)
    ErrorCampoNivel.UmbralRepetido -> stringResource(R.string.niv_error_umbral_repetido)
    ErrorCampoNivel.FechaInvalida -> stringResource(R.string.niv_error_fecha)
    ErrorCampoNivel.FechasAlReves -> stringResource(R.string.niv_error_fechas_al_reves)
    is ErrorCampoNivel.Servidor -> error.mensaje
}

@Composable
fun textoDe(error: ErrorNiveles): String = when (error) {
    ErrorNiveles.SinConexion -> stringResource(R.string.error_sin_conexion)
    ErrorNiveles.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
    ErrorNiveles.NoEncontrado -> stringResource(R.string.niv_error_no_encontrado)
    is ErrorNiveles.SinPermiso -> error.mensajeServidor ?: stringResource(R.string.error_prohibido)
    is ErrorNiveles.DelServidor -> error.mensaje ?: stringResource(R.string.cat_error_servidor)
}
