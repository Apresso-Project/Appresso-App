package com.appresso.app.data.remote

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Tag

/**
 * Saldo, ingresos y retiros directos de efectivo (6.3.1), solo del administrador, y solicitudes de
 * retiro del cajero (6.3.2). Contratos en docs/api-pagos.md y docs/api-solicitudes-retiro.md.
 * Respuestas: 201 registrado; 200 reintento de algo ya registrado.
 */
interface CajaApi {

    @GET("api/caja/saldos")
    suspend fun saldos(): Response<SaldosDto>

    @POST("api/caja/ingresos")
    suspend fun registrarIngreso(
        @Body solicitud: IngresoBody,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<MovimientoCajaDto>

    @POST("api/caja/retiros")
    suspend fun registrarRetiro(
        @Body solicitud: RetiroBody,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<MovimientoCajaDto>

    /** Historial de pagos, ingresos y retiros, del más reciente al más antiguo (6.3.2, RF-37). */
    @GET("api/caja/movimientos")
    suspend fun historial(
        @Query("pagina") pagina: Int,
        @Query("tamano") tamano: Int,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<HistorialDto>

    /** Cajero: queda pendiente y no cambia el saldo hasta que el administrador la apruebe. */
    @POST("api/solicitudes-retiro")
    suspend fun solicitarRetiro(
        @Body solicitud: SolicitudRetiroBody,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<SolicitudRetiroDto>
}

/** El servidor también envía las transferencias; esta pantalla solo muestra el efectivo. */
@Serializable
data class SaldosDto(
    @Serializable(with = DineroSerializer::class) val efectivo: BigDecimal,
)

@Serializable
data class IngresoBody(
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    /** Instante ISO-8601 en UTC. */
    val fecha: String,
    val concepto: String,
    val identificadorOperacion: String,
)

/** Sin fecha: la pone el servidor. */
@Serializable
data class RetiroBody(
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val concepto: String,
    val identificadorOperacion: String,
)

@Serializable
data class MovimientoCajaDto(
    val id: Long,
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val concepto: String,
    val registradoPorNombre: String,
)

/** Sin fecha ni cajero: los pone el servidor. */
@Serializable
data class SolicitudRetiroBody(
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val motivo: String,
    val identificadorOperacion: String,
)

/** Solicitud de retiro del cajero. Los datos de la resolución son nulos mientras está pendiente. */
@Serializable
data class SolicitudRetiroDto(
    val id: Long,
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val motivo: String,
    /** PENDIENTE, APROBADA o RECHAZADA. */
    val estado: String,
    val fechaSolicitud: String,
    val cajeroId: Long,
    val cajeroNombre: String,
    val resueltaPorId: Long? = null,
    val resueltaPorNombre: String? = null,
    val fechaResolucion: String? = null,
)

@Serializable
data class HistorialDto(
    val movimientos: List<MovimientoHistorialDto>,
    val pagina: Int,
    val hayMas: Boolean,
)

/**
 * Un movimiento del historial con su trazabilidad (RF-37). `registradoPor*` es quien lo originó (en un
 * retiro aprobado, el cajero que lo pidió) y `autorizadoPor*` el administrador que autorizó el retiro.
 */
@Serializable
data class MovimientoHistorialDto(
    val id: Long,
    /** PAGO, INGRESO o RETIRO. */
    val tipo: String,
    /** EFECTIVO o TRANSFERENCIA. */
    val medio: String,
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val concepto: String,
    val fecha: String,
    val registradoPorNombre: String,
    val autorizadoPorNombre: String? = null,
    val comandaId: Long? = null,
    val solicitudRetiroId: Long? = null,
)
