package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Instant

/** Totales de un medio de pago en la jornada: `saldoFinal = saldoInicial + ingresos − egresos`. */
data class TotalesMedio(
    val saldoInicial: BigDecimal,
    val ingresos: BigDecimal,
    val egresos: BigDecimal,
    val saldoFinal: BigDecimal,
)

/** La jornada abierta, con sus totales calculados por el servidor (6.5.1). */
data class ResumenJornada(
    val jornadaId: Long,
    val fechaApertura: Instant,
    val abiertaPor: String,
    val efectivo: TotalesMedio,
    val transferencias: TotalesMedio,
    /** Lo máximo que pueden sumar la base y el retiro del cierre. */
    val efectivoDisponible: BigDecimal,
)

/** La jornada ya cerrada: el informe del cierre. */
data class CierreJornada(
    val jornadaId: Long,
    val fechaCierre: Instant,
    val cerradaPor: String,
    /** Ya con el retiro del cierre entre los egresos. */
    val efectivo: TotalesMedio,
    val transferencias: TotalesMedio,
    val base: BigDecimal,
    val retiro: BigDecimal,
    /** Lo que queda en caja además de la base (el cajero lo pide con una solicitud de retiro). */
    val excedenteEnCaja: BigDecimal,
)

/**
 * Cierre de la jornada de caja (6.5.1, SCRUM-181). Nunca lanza por errores de red o del servidor.
 *
 * Reintentar un cierre es seguro: si el primero llegó, el servidor responde 409 («ya fue cerrada»)
 * y no cierra ni retira dos veces.
 */
interface CierreJornadaRepository {

    /** La jornada abierta; `Exito(null)` si no hay ninguna (404). */
    suspend fun jornadaActual(): ResultadoCatalogo<ResumenJornada?>

    /** [retiro] solo lo envía el administrador; null o 0 si no retira nada. */
    suspend fun cerrar(jornadaId: Long, base: BigDecimal, retiro: BigDecimal?): ResultadoCatalogo<CierreJornada>
}
