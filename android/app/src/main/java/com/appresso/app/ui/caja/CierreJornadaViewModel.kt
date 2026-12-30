package com.appresso.app.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.caja.CierreJornada
import com.appresso.app.data.caja.CierreJornadaRepository
import com.appresso.app.data.caja.ResumenJornada
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CampoCierre { BASE, RETIRO }

/** Problema de un campo del cierre. El ViewModel no conoce textos: la pantalla los traduce. */
sealed interface ErrorCampoCierre {
    data object Obligatorio : ErrorCampoCierre
    data object ValorInvalido : ErrorCampoCierre
    data object Negativo : ErrorCampoCierre

    /** La base más el retiro superan el efectivo disponible. */
    data object SuperaDisponible : ErrorCampoCierre

    /** Lo rechazó el servidor; el mensaje se muestra tal cual. */
    data class Servidor(val mensaje: String) : ErrorCampoCierre
}

/** Problema que no es de un campo. */
sealed interface ErrorCierre {
    /** No se sabe si se cerró. Reintentar es seguro: el servidor no cierra dos veces. */
    data object SinConexion : ErrorCierre

    /** Igual que [SinConexion]. */
    data object ErrorDelServidor : ErrorCierre

    /** El servidor lo rechazó (p. ej. otra persona ya la cerró) y no se cerró. */
    data class Rechazado(val mensajeServidor: String?) : ErrorCierre
}

/** Lo que se sabe de la jornada abierta. */
sealed interface CargaJornada {
    data object Cargando : CargaJornada
    data class Abierta(val resumen: ResumenJornada) : CargaJornada

    /** No hay jornada abierta (ya se cerró o no ha habido movimientos desde el último cierre). */
    data object SinJornada : CargaJornada

    /** No se pudo consultar. */
    data object NoDisponible : CargaJornada
}

/** Lo que se pregunta antes de cerrar. [quedaEnCaja] es el efectivo que quedará después del retiro. */
data class ConfirmacionCierre(val base: BigDecimal, val retiro: BigDecimal, val quedaEnCaja: BigDecimal)

data class CierreUiState(
    /** Solo el administrador retira el excedente al cerrar; el cajero envía una solicitud de retiro. */
    val puedeRetirar: Boolean,
    val carga: CargaJornada = CargaJornada.Cargando,
    val base: String = "",
    val retiro: String = "",
    val errores: Map<CampoCierre, ErrorCampoCierre> = emptyMap(),
    val porConfirmar: ConfirmacionCierre? = null,
    val enviando: Boolean = false,
    val error: ErrorCierre? = null,
    val cerrado: CierreJornada? = null,
) {
    val editable: Boolean get() = !enviando && cerrado == null
}

/**
 * Cierre de la jornada de caja (6.5.1, SCRUM-182): muestra los totales que calcula el servidor, pide la
 * base (y al administrador el retiro), valida que no superen el efectivo disponible y pregunta antes de
 * cerrar. Cancelar la pregunta no envía nada.
 */
class CierreJornadaViewModel(
    private val repositorio: CierreJornadaRepository,
    puedeRetirar: Boolean,
) : ViewModel() {

    private val _estado = MutableStateFlow(CierreUiState(puedeRetirar = puedeRetirar))
    val estado: StateFlow<CierreUiState> = _estado.asStateFlow()

    private var consulta: Job? = null

    init {
        cargar()
    }

    /** Vuelve a pedir los totales. No hace nada si ya se cerró: el informe es lo que se muestra. */
    fun cargar() {
        if (_estado.value.cerrado != null) return
        consulta?.cancel()
        _estado.update { it.copy(carga = CargaJornada.Cargando) }
        consulta = viewModelScope.launch {
            val carga = when (val r = repositorio.jornadaActual()) {
                is ResultadoCatalogo.Exito -> r.valor?.let { CargaJornada.Abierta(it) } ?: CargaJornada.SinJornada
                else -> CargaJornada.NoDisponible
            }
            _estado.update { it.copy(carga = carga) }
        }
    }

    fun onBaseChange(texto: String) = editar(CampoCierre.BASE) { it.copy(base = texto) }

    fun onRetiroChange(texto: String) = editar(CampoCierre.RETIRO) { it.copy(retiro = texto) }

    /** Cambiar un campo borra su error y el de «supera el disponible», que depende de los dos. */
    private fun editar(campo: CampoCierre, cambio: (CierreUiState) -> CierreUiState) = _estado.update { actual ->
        if (!actual.editable) return@update actual
        val errores = actual.errores.filter { (c, e) -> c != campo && e != ErrorCampoCierre.SuperaDisponible }
        cambio(actual).copy(errores = errores, error = null)
    }

    /** Valida los campos. Si están bien, pregunta antes de cerrar. */
    fun cerrar() {
        val actual = _estado.value
        val resumen = (actual.carga as? CargaJornada.Abierta)?.resumen
        if (!actual.editable || resumen == null) return
        val base = leer(actual.base, obligatorio = true)
        val retiro = if (actual.puedeRetirar) leer(actual.retiro, obligatorio = false) else Lectura.Valor(BigDecimal.ZERO)
        val errores = buildMap {
            (base as? Lectura.Error)?.let { put(CampoCierre.BASE, it.error) }
            (retiro as? Lectura.Error)?.let { put(CampoCierre.RETIRO, it.error) }
        }
        if (base !is Lectura.Valor || retiro !is Lectura.Valor) {
            _estado.value = actual.copy(errores = errores, error = null, porConfirmar = null)
            return
        }
        if (base.valor + retiro.valor > resumen.efectivoDisponible) {
            _estado.value = actual.copy(
                errores = buildMap {
                    put(CampoCierre.BASE, ErrorCampoCierre.SuperaDisponible)
                    if (retiro.valor.signum() > 0) put(CampoCierre.RETIRO, ErrorCampoCierre.SuperaDisponible)
                },
                error = null,
                porConfirmar = null,
            )
            return
        }
        _estado.value = actual.copy(
            errores = emptyMap(),
            error = null,
            porConfirmar = ConfirmacionCierre(base.valor, retiro.valor, resumen.efectivoDisponible - retiro.valor),
        )
    }

    /** Cancelar la pregunta no envía nada y deja los datos como estaban. */
    fun cancelarConfirmacion() = _estado.update { it.copy(porConfirmar = null) }

    /** Envía el cierre que se preguntó. Ignora una doble pulsación. */
    fun confirmar() {
        val actual = _estado.value
        val confirmacion = actual.porConfirmar ?: return
        val resumen = (actual.carga as? CargaJornada.Abierta)?.resumen ?: return
        if (actual.enviando) return
        _estado.value = actual.copy(porConfirmar = null, enviando = true, error = null)
        viewModelScope.launch {
            val retiro = confirmacion.retiro.takeIf { actual.puedeRetirar && it.signum() > 0 }
            val r = repositorio.cerrar(resumen.jornadaId, confirmacion.base, retiro)
            _estado.update { it.aplicar(r).copy(enviando = false) }
            // Si lo rechazó el servidor, los totales pudieron cambiar (o la jornada ya está cerrada).
            if (r is ResultadoCatalogo.Conflicto || r == ResultadoCatalogo.NoEncontrado) cargar()
        }
    }

    /** Un 401 no muestra nada: el cliente HTTP ya cerró la sesión y la app vuelve al login. */
    private fun CierreUiState.aplicar(r: ResultadoCatalogo<CierreJornada>): CierreUiState = when (r) {
        is ResultadoCatalogo.Exito -> copy(cerrado = r.valor)
        is ResultadoCatalogo.DatosInvalidos -> rechazar(r.mensaje, r.campos)
        is ResultadoCatalogo.Conflicto -> rechazar(r.mensaje, r.campos)
        is ResultadoCatalogo.SinPermiso -> rechazar(r.mensaje)
        ResultadoCatalogo.NoEncontrado -> rechazar(null)
        ResultadoCatalogo.SesionInvalida -> this
        ResultadoCatalogo.SinConexion -> copy(error = ErrorCierre.SinConexion)
        ResultadoCatalogo.ErrorDelServidor -> copy(error = ErrorCierre.ErrorDelServidor)
    }

    /** Pone cada error en su campo. Solo si ninguno es de un campo visible usa el mensaje general. */
    private fun CierreUiState.rechazar(mensaje: String?, campos: Map<String, String> = emptyMap()): CierreUiState {
        val porCampo = campos.mapNotNull { (nombre, texto) ->
            val campo = when (nombre) {
                "baseSiguienteJornada" -> CampoCierre.BASE
                "retiroExcedente" -> CampoCierre.RETIRO.takeIf { puedeRetirar }
                else -> null
            }
            campo?.let { it to ErrorCampoCierre.Servidor(texto) }
        }.toMap()
        return copy(errores = porCampo, error = if (porCampo.isEmpty()) ErrorCierre.Rechazado(mensaje) else null)
    }

    private sealed interface Lectura {
        data class Valor(val valor: BigDecimal) : Lectura
        data class Error(val error: ErrorCampoCierre) : Lectura
    }

    /** Las mismas reglas del servidor: hasta 12 enteros y 2 decimales, sin separador de miles, no negativo. */
    private fun leer(texto: String, obligatorio: Boolean): Lectura {
        val limpio = texto.trim()
        if (limpio.isEmpty()) {
            return if (obligatorio) Lectura.Error(ErrorCampoCierre.Obligatorio) else Lectura.Valor(BigDecimal.ZERO)
        }
        if (!VALOR.matches(limpio)) return Lectura.Error(ErrorCampoCierre.ValorInvalido)
        val valor = BigDecimal(limpio.replace(',', '.'))
        return if (valor.signum() < 0) Lectura.Error(ErrorCampoCierre.Negativo) else Lectura.Valor(valor)
    }

    companion object {
        // Sin separador de miles: «50.000» se rechaza en vez de leerse como 50.
        private val VALOR = Regex("""-?\d{1,12}([.,]\d{1,2})?""")

        fun factory(repositorio: CierreJornadaRepository, puedeRetirar: Boolean): ViewModelProvider.Factory =
            viewModelFactory { initializer { CierreJornadaViewModel(repositorio, puedeRetirar) } }
    }
}
