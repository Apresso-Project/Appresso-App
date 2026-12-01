package com.appresso.app.ui.comandas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.ComandasRepository
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.comandas.Mesa
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ListadoComandasUiState(
    val comandas: List<ComandaResumen> = emptyList(),
    val mesas: List<Mesa> = emptyList(),
    val filtroEstado: EstadoComanda? = null,
    val filtroMesaId: Long? = null,
    val cargando: Boolean = true,
    val cargandoMesas: Boolean = false,
    val error: ErrorComanda? = null,
    val errorMesas: ErrorComanda? = null,
)

class ListadoComandasViewModel(private val repositorio: ComandasRepository) : ViewModel() {
    private val _estado = MutableStateFlow(ListadoComandasUiState())
    val estado = _estado.asStateFlow()

    private var visible = false
    private var carga: Job? = null
    private var cargaMesas: Job? = null
    private var recargaPendiente = false

    fun reanudar() {
        visible = true
        actualizar()
    }

    fun pausar() {
        visible = false
        carga?.cancel()
        cargaMesas?.cancel()
        recargaPendiente = false
    }

    fun actualizar() {
        recargarComandas()
        if (!visible || cargaMesas?.isActive == true) return
        _estado.update { it.copy(cargandoMesas = true, errorMesas = null) }
        cargaMesas = viewModelScope.launch {
            val resultado = repositorio.listarMesas()
            ensureActive()
            _estado.update { estado ->
                when (resultado) {
                    is ResultadoCatalogo.Exito -> estado.copy(mesas = resultado.valor, cargandoMesas = false)
                    else -> estado.copy(cargandoMesas = false, errorMesas = resultado.aErrorComanda())
                }
            }
        }
    }

    fun filtrarPorEstado(estado: EstadoComanda?) = filtrar(estado, _estado.value.filtroMesaId)

    fun filtrarPorMesa(id: Long?) = filtrar(_estado.value.filtroEstado, id)

    fun quitarFiltros() = filtrar(null, null)

    fun cerrar() {
        pausar()
        _estado.value = ListadoComandasUiState()
    }

    private fun filtrar(estado: EstadoComanda?, mesaId: Long?) {
        val actual = _estado.value
        if (actual.filtroEstado == estado && actual.filtroMesaId == mesaId) return
        carga?.cancel()
        recargaPendiente = false
        _estado.update {
            it.copy(comandas = emptyList(), filtroEstado = estado, filtroMesaId = mesaId, error = null, cargando = true)
        }
        recargarComandas()
    }

    fun recargarComandas() {
        if (!visible) return
        if (carga?.isActive == true) {
            recargaPendiente = true
            return
        }
        val estado = _estado.value.filtroEstado
        val mesaId = _estado.value.filtroMesaId
        carga = viewModelScope.launch {
            do {
                recargaPendiente = false
                _estado.update { it.copy(cargando = true, error = null) }
                val resultado = repositorio.listarDelDia(estado, mesaId)
                ensureActive()
                _estado.update {
                    when (resultado) {
                        is ResultadoCatalogo.Exito -> it.copy(comandas = resultado.valor, cargando = false)
                        else -> it.copy(cargando = false, error = resultado.aErrorComanda())
                    }
                }
            } while (recargaPendiente)
        }
    }

    companion object {
        fun factory(repositorio: ComandasRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { ListadoComandasViewModel(repositorio) } }
    }
}
