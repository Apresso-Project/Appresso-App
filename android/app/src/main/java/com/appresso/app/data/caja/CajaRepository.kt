package com.appresso.app.data.caja

import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Instant

/** Movimiento de efectivo ya registrado en el libro de caja. */
data class MovimientoCaja(
    val id: Long,
    val valor: BigDecimal,
    val concepto: String,
    val registradoPor: String,
)

/**
 * Saldo, ingresos y retiros directos de efectivo (6.3.1) y solicitudes de retiro del cajero (6.3.2).
 * Nunca lanza por errores de red o del servidor.
 *
 * `identificadorOperacion` (un UUID) se genera **una vez por intento** y se reenvía igual, con los
 * mismos datos, si no se supo si la petición llegó: el servidor no lo registra dos veces (RNF-11).
 */
interface CajaRepository {

    /** Efectivo que hay ahora en caja, calculado por el servidor. */
    suspend fun saldoEfectivo(): ResultadoCatalogo<BigDecimal>

    suspend fun registrarIngreso(
        valor: BigDecimal,
        fecha: Instant,
        concepto: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja>

    suspend fun registrarRetiro(
        valor: BigDecimal,
        concepto: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja>

    /**
     * Envía la solicitud de retiro del cajero (6.3.2). Queda pendiente y no cambia el saldo. El
     * resultado usa el mismo modelo del formulario: [MovimientoCaja.concepto] es el motivo y
     * [MovimientoCaja.registradoPor] el cajero.
     */
    suspend fun solicitarRetiro(
        valor: BigDecimal,
        motivo: String,
        identificadorOperacion: String,
    ): ResultadoCatalogo<MovimientoCaja>

    /**
     * Una página del historial de caja (6.3.2, RF-37), desde 0. El administrador ve todo el historial;
     * el cajero, solo la jornada actual.
     */
    suspend fun historial(pagina: Int): ResultadoCatalogo<PaginaHistorial>

    companion object {
        /** Movimientos por página del historial. */
        const val TAMANO_PAGINA = 30
    }
}
