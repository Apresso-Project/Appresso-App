package com.appresso.app.ui.pagos

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.Comanda
import com.appresso.app.data.pagos.PagosRepository
import com.appresso.app.data.pagos.QrPagoRepository
import com.appresso.app.R
import com.appresso.app.ui.componentes.MarcoSeccion
import com.appresso.app.ui.theme.AppressoTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Sección «Cobros» del menú. Busca la comanda por número y abre su confirmación de pago. Con
 * transferencia, la confirmación muestra el QR del establecimiento ([qrRepositorio], 6.2.1).
 */
@Composable
fun CobrosRoute(
    rol: Rol,
    token: String?,
    repositorio: PagosRepository,
    consultarComanda: suspend (Long) -> ResultadoCatalogo<Comanda>,
    cambiosComandas: Flow<Long?>,
    onVolver: () -> Unit,
    modifier: Modifier = Modifier,
    qrRepositorio: QrPagoRepository? = null,
) {
    var texto by rememberSaveable(token) { mutableStateOf("") }
    var comandaId by rememberSaveable(token) { mutableStateOf<Long?>(null) }

    val id = comandaId
    if (id != null) {
        // La clave incluye la comanda y la sesión: otra comanda u otro usuario empiezan de cero y
        // con un identificador de operación nuevo.
        val viewModel: PagoViewModel = viewModel(
            key = "pago-$token-$id",
            factory = PagoViewModel.factory(id, rol, repositorio, consultarComanda, qrRepositorio),
        )
        LaunchedEffect(cambiosComandas, viewModel) {
            cambiosComandas.collect { afectada ->
                if (afectada == null || afectada == id) {
                    viewModel.estado.first { !it.cargandoComanda && !it.procesando }
                    viewModel.cargarComanda()
                }
            }
        }
        PagoRoute(
            viewModel = viewModel,
            onVolver = {
                comandaId = null
                texto = ""
            },
            modifier = modifier,
        )
        return
    }

    val numero = numeroDeComanda(texto)
    MarcoSeccion(titulo = stringResource(R.string.cobros_titulo), modifier = modifier) {
        Column(
            modifier = Modifier.imePadding().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.cobros_instruccion),
                style = MaterialTheme.typography.bodyLarge,
                color = AppressoTheme.colores.texto,
            )
            OutlinedTextField(
                value = texto,
                onValueChange = { texto = it.filter(Char::isDigit).take(12) },
                label = { Text(stringResource(R.string.cobros_numero_comanda)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { comandaId = numero },
                enabled = numero != null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = AppressoTheme.colores.primario),
            ) {
                Text(stringResource(R.string.cobros_continuar))
            }
            OutlinedButton(onClick = onVolver, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pago_volver))
            }
        }
    }
}
