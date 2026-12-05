package com.appresso.app.ui.comandas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.AlmacenAtendidas
import com.appresso.app.data.comandas.ComandaResumen
import com.appresso.app.data.comandas.ComandasRepository
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.tiemporeal.CambioCocina
import com.appresso.app.tiemporeal.MedidorCocina
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AvisosComandaListaUiState(
    /** Comandas que cocina ya marcó «Lista» y el mesero aún no atiende; las más recientes primero. */
    val avisos: List<ComandaResumen> = emptyList(),
    /** La última consulta falló: los avisos que se ven pueden estar atrasados. Se reintenta sola. */
    val desactualizado: Boolean = false,
)

/** Espera antes de reintentar una consulta que falló. */
internal const val ESPERA_REINTENTO_AVISOS_MS = 5_000L

/**
 * Aviso «comanda lista» del mesero (5.2.1, SCRUM-150, RF-25 y RF-26).
 *
 * **El aviso no se inventa en el dispositivo: sale de las comandas que el servidor tiene en `LISTA`**
 * (`GET /api/comandas?estado=LISTA`). Por eso persiste: sigue en pantalla mientras la comanda siga lista y
 * el mesero no la marque como atendida, aunque cambie de pantalla, gire el teléfono, pierda la conexión o
 * cierre y vuelva a abrir la app. Desaparece cuando el mesero toca «Atendida» ([atender], se recuerda en
 * el [AlmacenAtendidas]) o cuando la comanda deja de estar lista (se cobra o se cancela).
 *
 * Cada cambio de comanda que llega por WebSocket ([alCambiar]) vuelve a pedir la lista; nunca hay dos
 * consultas a la vez y, si llega un cambio durante una, se repite al terminar. Con un [medidor] cada
 * cambio se mide hasta que el aviso está en pantalla (plazo de 3 s, SCRUM-151).
 *
 * La lista de atendidas se limpia sola: tras cada consulta exitosa solo se conservan las que siguen en
 * `LISTA`.
 */
class AvisosComandaListaViewModel(
    private val repositorio: ComandasRepository,
    private val almacen: AlmacenAtendidas,
    private val medidor: MedidorCocina? = null,
    private val esperaReintentoMs: Long = ESPERA_REINTENTO_AVISOS_MS,
) : ViewModel() {

    private val _estado = MutableStateFlow(AvisosComandaListaUiState())
    val estado: StateFlow<AvisosComandaListaUiState> = _estado.asStateFlow()

    private var atendidas: Set<Long> = almacen.leer()
    private var listas: List<ComandaResumen> = emptyList()
    private var visible = false
    private var enCurso = false
    private var otraVez = false
    private var reintento: Job? = null
    private val porMedir = ArrayList<CambioCocina>()

    /** La app está en primer plano: se consulta ya (por si hubo cambios mientras no se escuchaba). */
    fun reanudar() {
        visible = true
        consultar()
    }

    fun pausar() {
        visible = false
        otraVez = false
        reintento?.cancel()
        reintento = null
    }

    /** Cambió una comanda (evento, reconexión o respaldo): se vuelve a pedir la lista de comandas listas. */
    fun alCambiar(cambio: CambioCocina) {
        if (!visible) return
        if (medidor != null && cambio.tipo != CambioCocina.RESPALDO) porMedir.add(cambio)
        consultar()
    }

    /** El mesero ya atendió esta comanda: su aviso se quita y no vuelve. */
    fun atender(comandaId: Long) {
        atendidas = atendidas + comandaId
        almacen.guardar(atendidas)
        publicar(desactualizado = _estado.value.desactualizado)
    }

    private fun consultar() {
        if (enCurso) {
            otraVez = true
            return
        }
        enCurso = true
        reintento?.cancel()
        reintento = null
        viewModelScope.launch {
            var fallo = false
            try {
                do {
                    otraVez = false
                    // Los cambios ya recibidos quedan cubiertos por esta consulta; los que lleguen mientras
                    // tanto esperan a la siguiente vuelta.
                    val cubiertos = porMedir.toList()
                    porMedir.clear()
                    when (val r = repositorio.listarDelDia(EstadoComanda.LISTA, null)) {
                        is ResultadoCatalogo.Exito -> {
                            listas = r.valor.filter { it.estado == EstadoComanda.LISTA }
                            limpiarAtendidas()
                            fallo = false
                            publicar(desactualizado = false)
                            cubiertos.forEach { medidor?.alMostrarse(it) }
                        }

                        // 401: el cliente HTTP ya cerró la sesión; no hay nada que avisar.
                        ResultadoCatalogo.SesionInvalida -> fallo = false

                        else -> {
                            fallo = true
                            publicar(desactualizado = true)
                        }
                    }
                } while (otraVez)
            } finally {
                enCurso = false
            }
            if (fallo && visible) {
                reintento = viewModelScope.launch {
                    delay(esperaReintentoMs)
                    reintento = null
                    consultar()
                }
            }
        }
    }

    /** Las atendidas que ya no están listas no hacen falta (una comanda no vuelve a `LISTA`). */
    private fun limpiarAtendidas() {
        val vigentes = atendidas.intersect(listas.map { it.id }.toSet())
        if (vigentes != atendidas) {
            atendidas = vigentes
            almacen.guardar(atendidas)
        }
    }

    private fun publicar(desactualizado: Boolean) {
        val avisos = listas.filter { it.id !in atendidas }
        _estado.update { it.copy(avisos = avisos, desactualizado = desactualizado) }
    }

    companion object {
        fun factory(
            repositorio: ComandasRepository,
            almacen: AlmacenAtendidas,
            medidor: MedidorCocina? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AvisosComandaListaViewModel(repositorio, almacen, medidor) }
        }
    }
}
