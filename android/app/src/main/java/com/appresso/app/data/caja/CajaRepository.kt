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
 * Saldo, ingresos y retiros directos de efectivo (6.3.1). Nunca lanza por errores de red o del servidor.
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
}
