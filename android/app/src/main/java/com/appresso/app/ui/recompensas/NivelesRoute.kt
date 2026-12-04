package com.appresso.app.ui.recompensas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Conecta la lista y el formulario de niveles con [NivelesViewModel]. */
@Composable
fun NivelesRoute(
    viewModel: NivelesViewModel,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val estado by viewModel.estado.collectAsStateWithLifecycle()

    NivelesScreen(
        estado = estado,
        onNuevo = viewModel::nuevoNivel,
        onEditar = viewModel::editar,
        onDesactivar = viewModel::desactivar,
        onActivar = viewModel::activar,
        onReintentar = viewModel::cargar,
        onVolver = onVolver,
        modifier = modifier,
    )

    estado.formulario?.let { FormularioNivelDialog(estado, it, viewModel) }
}
