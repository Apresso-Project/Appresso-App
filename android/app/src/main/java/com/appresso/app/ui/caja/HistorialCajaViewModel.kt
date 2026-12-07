package com.appresso.app.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.MovimientoHistorial
import com.appresso.app.data.catalogo.ResultadoCatalogo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistorialUiState(
    val cargando: Boolean = true,
    val movimientos: List<MovimientoHistorial> = emptyList(),
    /** La última página que llegó; -1 si todavía ninguna. */
    val pagina: Int = -1,
    val hayMas: Boolean = false,
    val cargandoMas: Boolean = false,
    val error: Boolean = false,
    /** El movimiento cuyo detalle se muestra. */
    val seleccionado: MovimientoHistorial? = null,
)

/**
 * Historial de caja con su trazabilidad (6.3.2, RF-37): pagos, ingresos y retiros, del más reciente al
 * más antiguo, por páginas. Tocar un movimiento muestra su detalle.
 */
class HistorialCajaViewModel(private val repositorio: CajaRepository) : ViewModel() {

    private val _estado = MutableStateFlow(HistorialUiState())
    val estado: StateFlow<HistorialUiState> = _estado.asStateFlow()

    private var consulta: Job? = null

    /** Vuelve a la primera página: al entrar y con «Reintentar». */
    fun cargar() {
        consulta?.cancel()
        _estado.update { it.copy(cargando = true, error = false, cargandoMas = false) }
        consulta = viewModelScope.launch {
            val r = repositorio.historial(0)
            _estado.update {
                if (r is ResultadoCatalogo.Exito) {
                    it.copy(cargando = false, movimientos = r.valor.movimientos, pagina = 0, hayMas = r.valor.hayMas)
                } else {
                    it.copy(cargando = false, error = true)
                }
            }
        }
    }

    /** La página siguiente, al final de la lista. Si entretanto llegó un movimiento nuevo, no se repite. */
    fun cargarMas() {
        val actual = _estado.value
        if (actual.cargando || actual.cargandoMas || !actual.hayMas) return
        _estado.update { it.copy(cargandoMas = true, error = false) }
        consulta = viewModelScope.launch {
            val siguiente = actual.pagina + 1
            val r = repositorio.historial(siguiente)
            _estado.update { estado ->
                if (r is ResultadoCatalogo.Exito) {
                    val vistos = estado.movimientos.mapTo(HashSet()) { it.id }
                    estado.copy(
                        cargandoMas = false,
                        movimientos = estado.movimientos + r.valor.movimientos.filter { it.id !in vistos },
                        pagina = siguiente,
                        hayMas = r.valor.hayMas,
                    )
                } else {
                    estado.copy(cargandoMas = false, error = true)
                }
            }
        }
    }

    fun seleccionar(movimiento: MovimientoHistorial) = _estado.update { it.copy(seleccionado = movimiento) }

    fun cerrarDetalle() = _estado.update { it.copy(seleccionado = null) }

    companion object {
        fun factory(repositorio: CajaRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { HistorialCajaViewModel(repositorio) } }
    }
}
