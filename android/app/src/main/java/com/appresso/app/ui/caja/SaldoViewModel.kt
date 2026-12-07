package com.appresso.app.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SaldoUiState {
    data object Cargando : SaldoUiState
    data class Disponible(val efectivo: BigDecimal) : SaldoUiState

    /** No se pudo consultar. No se deja el valor anterior: podría ya no ser el real. */
    data object NoDisponible : SaldoUiState
}

/** Saldo en efectivo que ve el administrador en «Caja». Lo calcula el servidor. */
class SaldoViewModel(private val repositorio: CajaRepository) : ViewModel() {

    private val _estado = MutableStateFlow<SaldoUiState>(SaldoUiState.Cargando)
    val estado: StateFlow<SaldoUiState> = _estado.asStateFlow()

    private var consulta: Job? = null

    /** Descarta la consulta anterior: pudo empezar antes del último movimiento. */
    fun cargar() {
        consulta?.cancel()
        _estado.value = SaldoUiState.Cargando
        consulta = viewModelScope.launch {
            _estado.value = when (val r = repositorio.saldoEfectivo()) {
                is ResultadoCatalogo.Exito -> SaldoUiState.Disponible(r.valor)
                else -> SaldoUiState.NoDisponible
            }
        }
    }

    companion object {
        fun factory(repositorio: CajaRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { SaldoViewModel(repositorio) } }
    }
}
