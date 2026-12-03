package com.appresso.app.data.remote

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * Ingresos y retiros directos de efectivo (6.3.1), solo del administrador. Contrato en
 * docs/api-pagos.md. Respuestas: 201 registrado; 200 reintento de un movimiento ya registrado.
 */
interface CajaApi {

    @POST("api/caja/ingresos")
    suspend fun registrarIngreso(@Body solicitud: IngresoBody): Response<MovimientoCajaDto>

    @POST("api/caja/retiros")
    suspend fun registrarRetiro(@Body solicitud: RetiroBody): Response<MovimientoCajaDto>
}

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
