package com.appresso.app.tiemporeal

import java.time.DateTimeException
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Algo que obliga a la pantalla de cocina a volver a pedir la lista (RF-26).
 *
 * @property fechaServidor cuándo lo publicó el servidor (`fecha` del evento); null si no viene de un
 * evento (por ejemplo, al reconectar) o no se pudo leer.
 * @property recibidoEn cuándo lo recibió este dispositivo. Con los dos se mide el plazo de 3 s
 * (SCRUM-93, [MedidorCocina]).
 */
data class CambioCocina(val tipo: String, val fechaServidor: Instant?, val recibidoEn: Instant) {
    companion object {
        /** Reconexión o salto en la secuencia: pudo perderse algo, hay que releer la lista. */
        const val RESINCRONIZACION = "RESINCRONIZACION"

        /** Relectura periódica mientras no hay conexión en vivo ([respaldoSinConexion]); no se mide. */
        const val RESPALDO = "RESPALDO"
    }
}

/** Cada cuánto se relee la lista mientras no hay conexión en vivo. */
const val RESPALDO_SIN_CONEXION_MS = 5_000L

/**
 * Respaldo de la conexión en vivo (5.1.1, SCRUM-115): mientras el WebSocket no esté [EstadoConexion.CONECTADO]
 * (conectando, esperando reintento o desconectado), pide releer la lista cada [cadaMs]. Así, si la red
 * deja pasar HTTP pero no WebSocket, o mientras el cliente reintenta, cocina sigue recibiendo comandas
 * nuevas sin que nadie toque la pantalla. Con la conexión activa no emite nada: mandan los eventos.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<InfoConexion>.respaldoSinConexion(
    cadaMs: Long = RESPALDO_SIN_CONEXION_MS,
    reloj: () -> Instant = Instant::now,
): Flow<CambioCocina> =
    map { it.estado == EstadoConexion.CONECTADO }
        .distinctUntilChanged()
        .flatMapLatest { conectado ->
            if (conectado) {
                emptyFlow()
            } else {
                flow {
                    while (true) {
                        delay(cadaMs)
                        emit(CambioCocina(CambioCocina.RESPALDO, null, reloj()))
                    }
                }
            }
        }

/**
 * Los eventos que cambian lo que ve cocina: `COMANDA_ESTADO_CAMBIADO` (aparece al enviarse, cambia de
 * estado, desaparece al cerrarse), `COMANDA_MODIFICADA` (productos agregados o quitados) y
 * `COMANDA_CANCELADA` (4.2.2: desaparece de la lista). `COMANDA_CREADA` se
 * descarta: nace `PENDIENTE` y aún no está en la lista de cocina. Los eventos del catálogo también.
 */
fun Flow<EventoTiempoReal>.cambiosDeCocina(reloj: () -> Instant = Instant::now): Flow<CambioCocina> =
    filter { it.afectaACocina() }.map { CambioCocina(it.tipo, leerFecha(it.fecha), reloj()) }

/**
 * Los eventos que cambian el aviso «comanda lista» del mesero (5.2.1): `COMANDA_ESTADO_CAMBIADO` (cocina la
 * marcó lista, o se cobró y salió de lista) y `COMANDA_CANCELADA`. Es el mismo evento que ve cocina, así
 * que se mide con el mismo [MedidorCocina].
 */
fun Flow<EventoTiempoReal>.cambiosDeAvisoLista(reloj: () -> Instant = Instant::now): Flow<CambioCocina> =
    filter { it.tipo == "COMANDA_ESTADO_CAMBIADO" || it.tipo == "COMANDA_CANCELADA" }
        .map { CambioCocina(it.tipo, leerFecha(it.fecha), reloj()) }

/** Cada aviso de reconexión o de secuencia saltada, como un cambio sin fecha. */
fun Flow<*>.comoResincronizacion(reloj: () -> Instant = Instant::now): Flow<CambioCocina> =
    map { CambioCocina(CambioCocina.RESINCRONIZACION, null, reloj()) }

internal fun EventoTiempoReal.afectaACocina(): Boolean =
    tipo == "COMANDA_ESTADO_CAMBIADO" || tipo == "COMANDA_MODIFICADA" || tipo == "COMANDA_CANCELADA"

private fun leerFecha(texto: String): Instant? = try {
    Instant.parse(texto)
} catch (e: DateTimeException) {
    null
}
