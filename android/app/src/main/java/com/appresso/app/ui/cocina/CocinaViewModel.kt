package com.appresso.app.ui.cocina

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.cocina.CocinaRepository
import com.appresso.app.data.cocina.ComandaCocina
import com.appresso.app.data.cocina.EstadoCocina
import com.appresso.app.data.cocina.NovedadCocina
import com.appresso.app.data.cocina.novedadesEntre
import com.appresso.app.tiemporeal.CambioCocina
import com.appresso.app.tiemporeal.MedidorCocina
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Por qué no se pudo cargar la lista; el texto que ve la persona se arma en la pantalla. */
sealed interface ErrorCocina {
    data object SinConexion : ErrorCocina
    data object ErrorDelServidor : ErrorCocina
    data class SinPermiso(val mensajeServidor: String?) : ErrorCocina
}

/** Por qué no se pudo avanzar una comanda (5.2.1). El texto que ve la persona se arma en la pantalla. */
sealed interface ErrorAvance {
    data object SinConexion : ErrorAvance
    data object ErrorDelServidor : ErrorAvance
    data class SinPermiso(val mensajeServidor: String?) : ErrorAvance

    /** 400 o 409: la comanda ya no estaba en el estado que se veía (otro la avanzó, la cancelaron). Se relee la lista. */
    data object YaCambio : ErrorAvance

    /** 404: la comanda ya no existe. */
    data object NoExiste : ErrorAvance
}

data class CocinaUiState(
    /**
     * Esta persona puede iniciar y terminar la preparación (cocinero y administrador, RF-25). Para los demás
     * roles los botones no se muestran.
     */
    val puedeCambiarEstado: Boolean = false,
    /** Comandas con un cambio de estado en camino: su botón queda desactivado para no enviarlo dos veces. */
    val avanzando: Set<Long> = emptySet(),
    /** El último avance que falló; se quita al tocarlo o al lograr otro. */
    val errorAvance: ErrorAvance? = null,
    /** De la más antigua a la más reciente por hora de envío (el orden lo da el servidor). */
    val comandas: List<ComandaCocina> = emptyList(),
    /** Solo la primera carga muestra el indicador; las del tiempo real son silenciosas. */
    val cargando: Boolean = false,
    /** Solo se muestra si no hay nada que enseñar: con una lista en pantalla se conserva y no se avisa. */
    val error: ErrorCocina? = null,
    /**
     * La última actualización automática falló: la lista que se ve es la última que llegó y puede estar
     * atrasada. Se reintenta sola; el aviso se quita cuando una consulta sale bien.
     */
    val desactualizada: Boolean = false,
    /**
     * Alertas visibles (5.1.1, RF-21): comandas que acaban de llegar y productos agregados o eliminados.
     * La más reciente primero. Cada una se quita sola tras [DURACION_AVISO_MS]; no exige que el cocinero
     * haga nada.
     */
    val avisos: List<AvisoCocina> = emptyList(),
) {
    /** Comandas con una alerta vigente: su tarjeta se resalta. */
    val resaltadas: Set<Long> get() = avisos.mapTo(HashSet()) { it.novedad.comandaId }
}

/** Una alerta en pantalla. [id] es único durante la vida de la pantalla. */
data class AvisoCocina(val id: Long, val novedad: NovedadCocina)

/** Esperas entre reintentos tras fallar una actualización en silencio; la última se repite. */
internal val ESPERAS_REINTENTO_MS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 30_000L)

/** Cuánto se ve una alerta antes de quitarse sola. */
internal const val DURACION_AVISO_MS = 20_000L

/** Máximo de alertas a la vez; las más viejas se descartan para no tapar las comandas. */
internal const val MAXIMO_AVISOS = 5

/**
 * Pantalla de cocina en tiempo real (SCRUM-92, RF-23, RF-24, RF-26): las comandas activas y sus
 * productos, de solo lectura. La lista siempre sale de `GET /api/comandas/cocina`; los eventos del
 * WebSocket solo avisan que hay que volver a pedirla ([alCambiar], ver `cambiosDeCocina`), así la
 * pantalla nunca queda con una foto parcial. Con un [medidor], cada cambio se mide desde que el
 * servidor lo publicó hasta que la lista nueva está en pantalla (plazo de 3 s, SCRUM-93).
 *
 * Si llega un cambio mientras se está pidiendo la lista, la consulta se repite al terminar: el cambio
 * pudo ocurrir después de que el servidor armó esa respuesta, y perderlo dejaría a cocina con una
 * comanda en un estado viejo hasta el siguiente evento. Nunca hay dos consultas a la vez, así una
 * respuesta vieja no puede pisar una nueva.
 *
 * Si una actualización automática falla (sin conexión o error del servidor), la pantalla conserva la
 * última lista, avisa que puede estar atrasada ([CocinaUiState.desactualizada]) y reintenta sola con
 * esperas crecientes hasta lograrlo.
 *
 * **Alertas (5.1.1, SCRUM-132):** cada lista nueva se compara con la anterior ([novedadesEntre]). Una
 * comanda que llega o un producto agregado o eliminado aparece en [CocinaUiState.avisos], resalta su
 * tarjeta y emite una señal en [alertas] (la pantalla hace sonar un tono). La primera carga no alerta:
 * todo sería «nuevo».
 */
class CocinaViewModel(
    private val repositorio: CocinaRepository,
    private val medidor: MedidorCocina? = null,
    private val esperasReintentoMs: List<Long> = ESPERAS_REINTENTO_MS,
    private val duracionAvisoMs: Long = DURACION_AVISO_MS,
    puedeCambiarEstado: Boolean = false,
) : ViewModel() {

    private val _estado = MutableStateFlow(CocinaUiState(puedeCambiarEstado = puedeCambiarEstado))
    val estado: StateFlow<CocinaUiState> = _estado.asStateFlow()

    /**
     * Una señal por cada lista que trajo novedades, con cuántas fueron. Es un evento de una sola vez (no
     * se repite al girar la pantalla); si se acumulan varias sin leer, suena una sola vez.
     */
    private val _alertas = Channel<Int>(Channel.CONFLATED)
    val alertas: Flow<Int> = _alertas.receiveAsFlow()

    /** Hay una lista base con la cual comparar (se cargó al menos una vez). */
    private var hayBase = false
    private var siguienteAviso = 1L
    private val vencimientos = HashMap<Long, Job>()

    private var enCurso = false
    private var otraVez = false
    private var reintento: Job? = null
    private var fallosSeguidos = 0
    private var actualizacionesActivas = true

    /** Cambios recibidos que aún no se han visto reflejados en pantalla (para medir el plazo, SCRUM-93). */
    private val porMedir = ArrayList<CambioCocina>()

    init {
        consultar(silencioso = false)
    }

    fun cargar() = consultar(silencioso = false)

    /** Quita una alerta antes de tiempo (tocarla). Opcional: se quitan solas. */
    fun descartarAviso(id: Long) {
        vencimientos.remove(id)?.cancel()
        _estado.update { s -> s.copy(avisos = s.avisos.filterNot { it.id == id }) }
    }

    /**
     * Avanza una comanda un paso (5.2.1, RF-25): pendiente → en preparación → lista. No hace nada si la
     * persona no puede cambiar estados, si la comanda ya está lista o si ya hay un cambio suyo en camino.
     * La lista no se modifica a mano: se vuelve a pedir al servidor, que es quien confirma el estado.
     */
    fun avanzar(comandaId: Long, destino: EstadoCocina) {
        val actual = _estado.value
        if (!actual.puedeCambiarEstado || comandaId in actual.avanzando) return
        val comanda = actual.comandas.firstOrNull { it.id == comandaId } ?: return
        val siguiente = when (comanda.estado) {
            EstadoCocina.PENDIENTE -> EstadoCocina.EN_PREPARACION
            EstadoCocina.EN_PREPARACION -> EstadoCocina.LISTA
            EstadoCocina.LISTA -> null
        }
        // El evento de otro cocinero puede llegar entre el dibujo del botón y el toque.
        if (siguiente != destino) {
            _estado.update { it.copy(errorAvance = ErrorAvance.YaCambio) }
            return
        }
        _estado.update { it.copy(avanzando = it.avanzando + comandaId, errorAvance = null) }
        viewModelScope.launch {
            val resultado = try {
                repositorio.cambiarPreparacion(comandaId, destino)
            } finally {
                _estado.update { it.copy(avanzando = it.avanzando - comandaId) }
            }
            val error = resultado.aErrorAvance()
            if (error != null) _estado.update { it.copy(errorAvance = error) }
            // Con éxito o con un rechazo por estado viejo, lo que se ve debe ser lo que dice el servidor.
            if (error == null || error == ErrorAvance.YaCambio || error == ErrorAvance.NoExiste) {
                consultar(silencioso = true)
            }
        }
    }

    fun descartarErrorAvance() = _estado.update { it.copy(errorAvance = null) }

    fun pausarActualizaciones() {
        actualizacionesActivas = false
        otraVez = false
        reintento?.cancel()
        reintento = null
    }

    fun reanudarActualizaciones() {
        if (actualizacionesActivas) return
        actualizacionesActivas = true
        if (_estado.value.desactualizada) consultar(silencioso = true)
    }

    /**
     * Cocina cambió (un evento del WebSocket o una reconexión): vuelve a pedir la lista sin indicador
     * de carga ni avisos de error. La pantalla lo llama mientras está visible (ver `AppressoRaiz`).
     */
    fun alCambiar(cambio: CambioCocina) {
        if (!actualizacionesActivas) return
        // El respaldo periódico no es un cambio publicado por el servidor: no hay plazo que medir.
        if (medidor != null && cambio.tipo != CambioCocina.RESPALDO) porMedir.add(cambio)
        consultar(silencioso = true)
    }

    private fun consultar(silencioso: Boolean) {
        if (enCurso) {
            otraVez = true
            return
        }
        enCurso = true
        reintento?.cancel()
        reintento = null
        if (!silencioso) _estado.update { it.copy(cargando = true, error = null) }
        viewModelScope.launch {
            var reintentar: Boolean
            try {
                var silenciosa = silencioso
                do {
                    otraVez = false
                    // Los cambios que ya llegaron quedan cubiertos por esta consulta; los que lleguen
                    // mientras tanto esperan a la siguiente vuelta.
                    val cubiertos = porMedir.toList()
                    porMedir.clear()
                    val resultado = repositorio.consultar()
                    val mostrada = aplicar(resultado, silenciosa)
                    if (mostrada) cubiertos.forEach { medidor?.alMostrarse(it) }
                    reintentar = silenciosa && !mostrada && resultado.esTransitorio()
                    silenciosa = true
                } while (otraVez)
            } finally {
                enCurso = false
                _estado.update { it.copy(cargando = false) }
            }
            // Una lista que no se pudo actualizar no se deja así hasta el próximo evento.
            if (reintentar && actualizacionesActivas) {
                programarReintento()
            } else {
                fallosSeguidos = 0
            }
        }
    }

    /** Agrega las alertas (la más reciente primero), programa que se quiten solas y pide el tono. */
    private fun avisar(novedades: List<NovedadCocina>) {
        val nuevos = novedades.map { AvisoCocina(siguienteAviso++, it) }.asReversed()
        _estado.update { s ->
            val todos = nuevos + s.avisos
            todos.drop(MAXIMO_AVISOS).forEach { vencimientos.remove(it.id)?.cancel() }
            s.copy(avisos = todos.take(MAXIMO_AVISOS))
        }
        nuevos.forEach { aviso ->
            vencimientos[aviso.id] = viewModelScope.launch {
                delay(duracionAvisoMs)
                vencimientos.remove(aviso.id)
                _estado.update { s -> s.copy(avisos = s.avisos.filterNot { it.id == aviso.id }) }
            }
        }
        _alertas.trySend(novedades.size)
    }

    private fun ResultadoCatalogo<*>.esTransitorio() =
        this == ResultadoCatalogo.SinConexion || this == ResultadoCatalogo.ErrorDelServidor

    private fun programarReintento() {
        val espera = esperasReintentoMs[minOf(fallosSeguidos, esperasReintentoMs.size - 1)]
        fallosSeguidos++
        reintento = viewModelScope.launch {
            delay(espera)
            reintento = null
            consultar(silencioso = true)
        }
    }

    /** Devuelve true si la lista nueva quedó en pantalla. */
    private fun aplicar(resultado: ResultadoCatalogo<List<ComandaCocina>>, silenciosa: Boolean): Boolean =
        when (resultado) {
            is ResultadoCatalogo.Exito -> {
                val novedades = if (hayBase) novedadesEntre(_estado.value.comandas, resultado.valor) else emptyList()
                hayBase = true
                _estado.update {
                    it.copy(cargando = false, comandas = resultado.valor, error = null, desactualizada = false)
                }
                if (novedades.isNotEmpty()) avisar(novedades)
                true
            }

            else -> {
                if (!silenciosa) {
                    _estado.update { it.copy(cargando = false, error = resultado.aError()) }
                } else if (resultado.esTransitorio()) {
                    _estado.update { it.copy(desactualizada = true) }
                }
                false
            }
        }

    /** 401 no muestra nada (el cliente HTTP cierra la sesión); 403 y sin conexión también los avisa ese cliente, pero aquí se explican porque la pantalla queda vacía. */
    private fun ResultadoCatalogo<*>.aError(): ErrorCocina? = when (this) {
        is ResultadoCatalogo.Exito -> null
        ResultadoCatalogo.SesionInvalida -> null
        is ResultadoCatalogo.SinPermiso -> ErrorCocina.SinPermiso(mensaje)
        ResultadoCatalogo.SinConexion -> ErrorCocina.SinConexion
        else -> ErrorCocina.ErrorDelServidor
    }

    private fun ResultadoCatalogo<Unit>.aErrorAvance(): ErrorAvance? = when (this) {
        is ResultadoCatalogo.Exito -> null
        ResultadoCatalogo.SesionInvalida -> null // el cliente HTTP ya cerró la sesión
        is ResultadoCatalogo.SinPermiso -> ErrorAvance.SinPermiso(mensaje)
        is ResultadoCatalogo.DatosInvalidos, is ResultadoCatalogo.Conflicto -> ErrorAvance.YaCambio
        ResultadoCatalogo.NoEncontrado -> ErrorAvance.NoExiste
        ResultadoCatalogo.SinConexion -> ErrorAvance.SinConexion
        ResultadoCatalogo.ErrorDelServidor -> ErrorAvance.ErrorDelServidor
    }

    companion object {
        fun factory(
            repositorio: CocinaRepository,
            medidor: MedidorCocina? = null,
            puedeCambiarEstado: Boolean = false,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { CocinaViewModel(repositorio, medidor, puedeCambiarEstado = puedeCambiarEstado) }
        }
    }
}
