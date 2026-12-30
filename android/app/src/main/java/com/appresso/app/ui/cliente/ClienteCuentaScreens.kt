package com.appresso.app.ui.cliente

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.tema.ModoTema
import com.appresso.app.permisos.Opcion
import com.appresso.app.ui.componentes.EncabezadoOnda
import com.appresso.app.ui.componentes.SelectorTema
import com.appresso.app.ui.componentes.TarjetaSeccion
import com.appresso.app.ui.componentes.TituloEnCabecera
import com.appresso.app.ui.inicio.TarjetaOpcion
import com.appresso.app.ui.menu.MensajeConBorde
import com.appresso.app.ui.mispuntos.ErrorMisPuntos
import com.appresso.app.ui.mispuntos.MisPuntosUiState
import com.appresso.app.ui.theme.AppressoTheme

@Composable
internal fun ClientePuntosScreen(
    estado: MisPuntosUiState,
    onActualizar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().background(AppressoTheme.colores.fondo).verticalScroll(rememberScrollState()),
    ) {
        EncabezadoOnda { TituloEnCabecera(stringResource(R.string.opcion_mis_puntos)) }
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            estado.cliente?.let { cliente ->
                TarjetaSeccion(color = AppressoTheme.colores.superficieSuave) {
                    Text(
                        stringResource(R.string.cliente_saldo_disponible),
                        style = MaterialTheme.typography.labelLarge,
                        color = AppressoTheme.colores.primario,
                    )
                    Text(
                        stringResource(R.string.cliente_saldo_puntos, cliente.puntos),
                        style = MaterialTheme.typography.displaySmall,
                        color = AppressoTheme.colores.primario,
                    )
                    if (estado.sinPedidosPagados) {
                        Text(
                            stringResource(R.string.cliente_puntos_primer_pedido),
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppressoTheme.colores.primario,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
            }
            estado.error?.let { error ->
                MensajeConBorde(
                    if (estado.cliente != null) stringResource(R.string.cliente_puntos_desactualizados)
                    else textoDePuntos(error),
                )
            }
            if (estado.cargando) {
                CircularProgressIndicator(Modifier.size(24.dp), color = AppressoTheme.colores.acento, strokeWidth = 3.dp)
            }
            TextButton(onClick = onActualizar, enabled = !estado.cargando) {
                Text(stringResource(R.string.cliente_actualizar_puntos))
            }
        }
    }
}

@Composable
internal fun ClientePerfilScreen(
    nombre: String,
    onMisDatos: () -> Unit,
    onRecompensas: () -> Unit,
    modoTema: ModoTema,
    onCambiarTema: (ModoTema) -> Unit,
    onCerrarSesion: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.fillMaxSize().background(AppressoTheme.colores.fondo).verticalScroll(rememberScrollState()),
    ) {
        EncabezadoOnda {
            TituloEnCabecera(
                titulo = stringResource(R.string.cliente_tab_perfil),
                etiqueta = nombre.ifBlank { stringResource(R.string.app_name) },
            )
        }
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TarjetaOpcion(Opcion.RECOMPENSAS_Y_PROMOCIONES, onClick = onRecompensas)
            TarjetaOpcion(Opcion.MIS_DATOS, onClick = onMisDatos)
            SelectorTema(modoTema, onCambiarTema)
            TextButton(onClick = onCerrarSesion) {
                Text(stringResource(R.string.inicio_cerrar_sesion), color = AppressoTheme.colores.primario)
            }
        }
    }
}

@Composable
private fun textoDePuntos(error: ErrorMisPuntos): String = when (error) {
    ErrorMisPuntos.SinRegistro -> stringResource(R.string.cliente_puntos_sin_registro)
    is ErrorMisPuntos.SinPermiso -> error.mensaje ?: stringResource(R.string.error_prohibido)
    ErrorMisPuntos.SinConexion -> stringResource(R.string.error_sin_conexion)
    ErrorMisPuntos.ErrorDelServidor -> stringResource(R.string.cat_error_servidor)
}
