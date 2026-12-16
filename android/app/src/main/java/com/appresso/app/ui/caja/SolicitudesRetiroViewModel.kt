package com.appresso.app.ui.caja

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.caja.EstadoSolicitud
import com.appresso.app.data.caja.SolicitudRetiro
import com.appresso.app.data.caja.SolicitudesRetiroRepository
import com.appresso.app.data.catalogo.ResultadoCatalogo
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** La decisión que se está preguntando antes de enviarla. */
data class DecisionPorConfirmar(val solicitud: SolicitudRetiro, val aprobar: Boolean)

/** Lo que se le cuenta a la persona después de decidir. El ViewModel no conoce textos. */
sealed interface AvisoSolicitudes {
    data class Aprobada(val solicitud: SolicitudRetiro) : AvisoSolicitudes
    data class Rechazada(val solicitud: SolicitudRetiro) : AvisoSolicitudes

    /** El servidor no la aplicó (ya estaba resuelta, el efectivo no alcanza, sin permiso). */
    data class NoAplicada(val mensajeServidor: String?) : AvisoSolicitudes

    /** No se sabe si se aplicó: la lista se vuelve a consultar. Reintentar es seguro. */
    data object Incierta : AvisoSolicitudes
}

data class SolicitudesUiState(
    val cargando: Boolean = true,
    /** Pendientes primero (la más antigua arriba, se atiende en orden); después las resueltas, recientes primero. */
    val solicitudes: List<SolicitudRetiro> = emptyList(),
    /** No se pudo consultar la lista. */
    val errorCarga: Boolean = false,
    val porConfirmar: DecisionPorConfirmar? = null,
    /** La solicitud cuya decisión se está enviando. */
    val decidiendo: Long? = null,
    val aviso: AvisoSolicitudes? = null,
) {
    val pendientes: List<SolicitudRetiro> get() = solicitudes.filter { it.estado == EstadoSolicitud.PENDIENTE }
    val resueltas: List<SolicitudRetiro> get() = solicitudes.filter { it.estado != EstadoSolicitud.PENDIENTE }
}

/**
 * Lista de solicitudes de retiro (6.3.2). El administrador aprueba o rechaza las pendientes (RF-36),
 * siempre con una pregunta antes; el cajero solo consulta las suyas.
 *
 * Después de un conflicto (otro administrador ya la resolvió o el efectivo no alcanza) o de un
 * resultado incierto, la lista se vuelve a pedir: así lo que se ve es lo que hay en el servidor.
 */
class SolicitudesRetiroViewModel(private val repositorio: SolicitudesRetiroRepository) : ViewModel() {

    private val _estado = MutableStateFlow(SolicitudesUiState())
    val estado: StateFlow<SolicitudesUiState> = _estado.asStateFlow()

    private var consulta: Job? = null

    /** Al entrar, al volver a la app y cuando llega un aviso push. Descarta la consulta anterior. */
    fun cargar() {
        consulta?.cancel()
        _estado.update { it.copy(cargando = true) }
        consultar()
    }

    /** La consulta periódica conserva la lista visible y espera si ya hay una petición en curso. */
    fun recargarEnSilencio() {
        if (consulta?.isActive == true) return
        consultar()
    }

    private fun consultar() {
        consulta = viewModelScope.launch {
            val r = repositorio.listar()
            _estado.update {
                when (r) {
                    is ResultadoCatalogo.Exito -> it.copy(cargando = false, errorCarga = false, solicitudes = ordenar(r.valor))
                    // Se deja la lista anterior a la vista, con el aviso de que no se pudo actualizar.
                    else -> it.copy(cargando = false, errorCarga = true)
                }
            }
        }
    }

    fun pedirDecision(solicitud: SolicitudRetiro, aprobar: Boolean) = _estado.update {
        if (it.decidiendo != null || solicitud.estado != EstadoSolicitud.PENDIENTE) it
        else it.copy(porConfirmar = DecisionPorConfirmar(solicitud, aprobar), aviso = null)
    }

    fun cancelarDecision() = _estado.update { it.copy(porConfirmar = null) }

    /** Envía la decisión que se preguntó. Ignora una doble pulsación. */
    fun confirmarDecision() {
        val actual = _estado.value
        val decision = actual.porConfirmar ?: return
        if (actual.decidiendo != null) return
        _estado.update { it.copy(porConfirmar = null, decidiendo = decision.solicitud.id, aviso = null) }
        viewModelScope.launch {
            val r = repositorio.decidir(decision.solicitud.id, decision.aprobar)
            _estado.update { estado ->
                when (r) {
                    is ResultadoCatalogo.Exito -> estado.copy(
                        decidiendo = null,
                        solicitudes = ordenar(estado.solicitudes.map { if (it.id == r.valor.id) r.valor else it }),
                        aviso = if (r.valor.estado == EstadoSolicitud.APROBADA) {
                            AvisoSolicitudes.Aprobada(r.valor)
                        } else {
                            AvisoSolicitudes.Rechazada(r.valor)
                        },
                    )
                    is ResultadoCatalogo.Conflicto -> estado.copy(decidiendo = null, aviso = AvisoSolicitudes.NoAplicada(r.mensaje))
                    is ResultadoCatalogo.SinPermiso -> estado.copy(decidiendo = null, aviso = AvisoSolicitudes.NoAplicada(r.mensaje))
                    is ResultadoCatalogo.DatosInvalidos -> estado.copy(decidiendo = null, aviso = AvisoSolicitudes.NoAplicada(r.mensaje))
                    ResultadoCatalogo.NoEncontrado -> estado.copy(decidiendo = null, aviso = AvisoSolicitudes.NoAplicada(null))
                    // Un 401 ya cerró la sesión; la app vuelve al login.
                    ResultadoCatalogo.SesionInvalida -> estado.copy(decidiendo = null)
                    ResultadoCatalogo.SinConexion, ResultadoCatalogo.ErrorDelServidor ->
                        estado.copy(decidiendo = null, aviso = AvisoSolicitudes.Incierta)
                }
            }
            if (r !is ResultadoCatalogo.Exito && r != ResultadoCatalogo.SesionInvalida) cargar()
        }
    }

    fun descartarAviso() = _estado.update { it.copy(aviso = null) }

    companion object {
        internal fun ordenar(lista: List<SolicitudRetiro>): List<SolicitudRetiro> {
            val (pendientes, resueltas) = lista.partition { it.estado == EstadoSolicitud.PENDIENTE }
            return pendientes.sortedBy { it.fechaSolicitud } +
                resueltas.sortedByDescending { it.fechaResolucion ?: it.fechaSolicitud }
        }

        fun factory(repositorio: SolicitudesRetiroRepository): ViewModelProvider.Factory =
            viewModelFactory { initializer { SolicitudesRetiroViewModel(repositorio) } }
    }
}
