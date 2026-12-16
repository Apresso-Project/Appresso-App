package com.appresso.app.data.caja

import java.math.BigDecimal
import java.time.Instant

enum class TipoMovimientoCaja { PAGO, INGRESO, RETIRO }

enum class MedioCaja { EFECTIVO, TRANSFERENCIA }

/**
 * Un movimiento del libro de caja con su trazabilidad (6.3.2, RF-37).
 *
 * @property registradoPor quien lo originó: en un pago, quien lo confirmó; en un ingreso o retiro
 *   directo, el administrador; en un retiro aprobado, el cajero que lo solicitó
 * @property autorizadoPor el administrador que autorizó el retiro; null en pagos e ingresos
 * @property solicitudRetiroId la solicitud que originó el retiro, solo si fue aprobada
 */
data class MovimientoHistorial(
    val id: Long,
    val tipo: TipoMovimientoCaja,
    val medio: MedioCaja,
    val valor: BigDecimal,
    val concepto: String,
    val fecha: Instant,
    val registradoPor: String,
    val autorizadoPor: String? = null,
    val comandaId: Long? = null,
    val solicitudRetiroId: Long? = null,
) {
    /** ¿Resta del saldo? Los retiros restan; pagos e ingresos suman. */
    val resta: Boolean get() = tipo == TipoMovimientoCaja.RETIRO

    /** Un retiro que pidió un cajero y aprobó el administrador. */
    val esRetiroSolicitado: Boolean get() = solicitudRetiroId != null
}

/** Una página del historial, del más reciente al más antiguo. */
data class PaginaHistorial(val movimientos: List<MovimientoHistorial>, val hayMas: Boolean)
