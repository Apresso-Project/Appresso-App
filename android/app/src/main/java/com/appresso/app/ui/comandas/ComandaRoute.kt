package com.appresso.app.ui.comandas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.appresso.app.R
import com.appresso.app.ui.login.CampoTexto
import com.appresso.app.ui.theme.AppressoTheme

/** Conecta [ComandaScreen] con [ComandaViewModel]. */
@Composable
fun ComandaRoute(
    viewModel: ComandaViewModel,
    onVolver: () -> Unit,
    desdeListado: Boolean,
    modifier: Modifier = Modifier,
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()

    // La cancelación libera la mesa. Se vuelve a la pantalla que abrió el detalle.
    LaunchedEffect(estado.cancelada) {
        if (estado.cancelada) {
            viewModel.cancelacionAtendida()
            onVolver()
        }
    }

    ComandaScreen(
        estado = estado,
        onFiltrar = viewModel::filtrarPorCategoria,
        onAgregar = viewModel::agregar,
        onQuitar = viewModel::quitar,
        onObservaciones = viewModel::cambiarObservaciones,
        onVerResumen = viewModel::verResumen,
        onSeguirEditando = viewModel::seguirEditando,
        onGuardar = viewModel::guardar,
        onReintentarMenu = viewModel::cargarMenu,
        onReintentarDetalle = viewModel::cargarDetalle,
        onConfirmarEnvio = viewModel::confirmar,
        onAbrirVinculacion = viewModel::abrirVinculacion,
        onVolver = onVolver,
        desdeListado = desdeListado,
        modifier = modifier,
        onEmpezarAAgregar = viewModel::empezarAAgregar,
        onDescartarAgregado = viewModel::descartarAgregado,
        onPedirQuitarLinea = viewModel::pedirQuitar,
        onPedirCancelar = viewModel::pedirCancelar,
        onConfirmarModificacion = viewModel::confirmarModificacion,
        onDescartarConfirmacion = viewModel::descartarConfirmacion,
    )

    estado.vinculacion?.let { formulario ->
        DialogoVinculacion(
            formulario = formulario,
            clienteYaVinculado = estado.guardada?.clienteId != null,
            onDocumento = viewModel::cambiarDocumento,
            onVincular = viewModel::vincularCliente,
            onCerrar = viewModel::cerrarVinculacion,
        )
    }
}

@Composable
private fun DialogoVinculacion(
    formulario: VinculacionUiState,
    clienteYaVinculado: Boolean,
    onDocumento: (String) -> Unit,
    onVincular: () -> Unit,
    onCerrar: () -> Unit,
) {
    val noEncontrado = formulario.error == ErrorComanda.ClienteNoEncontrado
    AlertDialog(
        onDismissRequest = onCerrar,
        containerColor = AppressoTheme.colores.fondo,
        title = { Text(stringResource(R.string.comanda_vincular_cliente), color = AppressoTheme.colores.primario) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CampoTexto(
                    etiqueta = stringResource(R.string.registro_documento),
                    placeholder = stringResource(R.string.registro_documento_placeholder),
                    valor = formulario.documento,
                    onValorChange = onDocumento,
                    soloLectura = formulario.vinculando,
                    error = formulario.error?.takeIf { it == ErrorComanda.DocumentoInvalido }?.let { textoDe(it) },
                    teclado = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Search),
                    acciones = KeyboardActions(onSearch = { onVincular() }),
                )
                formulario.error?.takeUnless { it == ErrorComanda.DocumentoInvalido }?.let {
                    MensajeConBorde(textoDe(it))
                }
                if (noEncontrado) Text(stringResource(R.string.cliente_no_encontrado_ayuda))
            }
        },
        confirmButton = {
            BotonPrimario(
                texto = stringResource(
                    if (formulario.vinculando) R.string.comanda_vinculando else R.string.comanda_buscar_vincular,
                ),
                onClick = onVincular,
                habilitado = !formulario.vinculando && formulario.documento.isNotBlank(),
            )
        },
        dismissButton = {
            val etiqueta = if (noEncontrado && !clienteYaVinculado) {
                R.string.comanda_continuar_sin_cliente
            } else {
                R.string.mesa_form_cancelar
            }
            TextButton(onClick = onCerrar, enabled = !formulario.vinculando) {
                Text(stringResource(etiqueta), color = AppressoTheme.colores.primario)
            }
        },
    )
}
