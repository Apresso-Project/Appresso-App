package com.appresso.app.data.remote

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Tag

/**
 * Cierre de la jornada de caja (6.5.1), del cajero y del administrador. Contrato en
 * docs/api-cierre-jornada.md.
 */
interface JornadasApi {

    /** Totales de la jornada abierta. 404 si no hay ninguna abierta. */
    @GET("api/jornadas/actual")
    suspend fun actual(@Tag sesion: TokenSesionSolicitud? = null): Response<ResumenJornadaDto>

    /** Cierra la jornada. 200 con el informe; 409 si ya estaba cerrada o el efectivo no alcanza. */
    @POST("api/jornadas/cierre")
    suspend fun cerrar(
        @Body solicitud: CierreJornadaBody,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<CierreJornadaDto>
}

@Serializable
data class TotalesMedioDto(
    @Serializable(with = DineroSerializer::class) val saldoInicial: BigDecimal,
    @Serializable(with = DineroSerializer::class) val ingresos: BigDecimal,
    @Serializable(with = DineroSerializer::class) val egresos: BigDecimal,
    @Serializable(with = DineroSerializer::class) val saldoFinal: BigDecimal,
)

@Serializable
data class ResumenJornadaDto(
    val jornadaId: Long,
    /** Instante ISO-8601 en UTC. */
    val fechaApertura: String,
    val abiertaPorNombre: String,
    val efectivo: TotalesMedioDto,
    val transferencias: TotalesMedioDto,
    @Serializable(with = DineroSerializer::class) val efectivoDisponible: BigDecimal,
)

/** Sin fecha ni usuario: los pone el servidor. Sin [retiroExcedente] si no se retira nada (el cajero nunca lo envía). */
@Serializable
data class CierreJornadaBody(
    val jornadaId: Long,
    @Serializable(with = DineroSerializer::class) val baseSiguienteJornada: BigDecimal,
    @Serializable(with = DineroSerializer::class) val retiroExcedente: BigDecimal? = null,
)

@Serializable
data class CierreJornadaDto(
    val jornadaId: Long,
    val fechaCierre: String,
    val cerradaPorNombre: String,
    val efectivo: TotalesMedioDto,
    val transferencias: TotalesMedioDto,
    @Serializable(with = DineroSerializer::class) val efectivoDisponible: BigDecimal,
    @Serializable(with = DineroSerializer::class) val baseSiguienteJornada: BigDecimal,
    @Serializable(with = DineroSerializer::class) val retiroExcedente: BigDecimal,
    @Serializable(with = DineroSerializer::class) val excedenteEnCaja: BigDecimal,
)
