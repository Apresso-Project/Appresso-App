package com.appresso.app.ui.mispuntos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.clientes.Cliente
import com.appresso.app.data.clientes.ClientesRepository
import com.appresso.app.data.clientes.ResultadoBusqueda
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Por qué no se pudo mostrar el saldo. */
sealed interface ErrorMisPuntos {
    /** La cuenta no tiene registro de cliente (404). */
    data object SinRegistro : ErrorMisPuntos
    data class SinPermiso(val mensaje: String?) : ErrorMisPuntos
    data object SinConexion : ErrorMisPuntos
    data object ErrorDelServidor : ErrorMisPuntos
}

data class MisPuntosUiState(
    val cargando: Boolean = false,
    /** El último saldo que llegó; se conserva si una actualización falla. */
    val cliente: Cliente? = null,
    val error: ErrorMisPuntos? = null,
) {
    /** Mensaje para animarlo: todavía no tiene ningún pedido pagado (7.2.2). */
    val sinPedidosPagados: Boolean get() = cliente != null && cliente.pedidosPagados == 0L
}

/**
 * "Mis puntos de fidelidad" (HU 7.2.2, RF-55): el saldo del cliente que inició sesión. Se pide al
 * servidor al volver a la pantalla o al actualizar. Ante un error de red, la UI puede mostrar
 * el último saldo de esta sesión, con aviso de que la consulta falló.
 */
class MisPuntosViewModel(private val repositorio: ClientesRepository) : ViewModel() {

    private val _estado = MutableStateFlow(MisPuntosUiState())
    val estado: StateFlow<MisPuntosUiState> = _estado.asStateFlow()

    fun cargar() {
        if (_estado.value.cargando) return
        _estado.update { it.copy(cargando = true, error = null) }
        viewModelScope.launch {
            val r = repositorio.misPuntos()
            _estado.update {
                when (r) {
                    is ResultadoBusqueda.Encontrado -> it.copy(cargando = false, cliente = r.cliente)
                    ResultadoBusqueda.NoEncontrado -> it.copy(cargando = false, cliente = null, error = ErrorMisPuntos.SinRegistro)
                    is ResultadoBusqueda.SinPermiso ->
                        it.copy(cargando = false, cliente = null, error = ErrorMisPuntos.SinPermiso(r.mensaje))
                    ResultadoBusqueda.SinConexion -> it.copy(cargando = false, error = ErrorMisPuntos.SinConexion)
                    ResultadoBusqueda.ErrorDelServidor -> it.copy(cargando = false, error = ErrorMisPuntos.ErrorDelServidor)
                }
            }
        }
    }

    companion object {
        fun factory(repositorio: ClientesRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { MisPuntosViewModel(repositorio) } }
    }
}
