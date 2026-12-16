package com.appresso.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Tag

/**
 * Consulta y decisión de las solicitudes de retiro (6.3.2, RF-36). El administrador ve las de todos
 * los cajeros y decide; el cajero ve solo las suyas. Contrato en docs/api-solicitudes-retiro.md.
 */
interface SolicitudesRetiroApi {

    /** Las 100 más recientes. [estado]: PENDIENTE, APROBADA, RECHAZADA o null para todas. */
    @GET("api/solicitudes-retiro")
    suspend fun listar(
        @Query("estado") estado: String? = null,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<List<SolicitudRetiroDto>>

    /** Solo el administrador. 409 si ya estaba resuelta o si el efectivo no alcanza para aprobarla. */
    @PATCH("api/solicitudes-retiro/{id}/decision")
    suspend fun decidir(
        @Path("id") id: Long,
        @Body decision: DecisionBody,
        @Tag sesion: TokenSesionSolicitud? = null,
    ): Response<SolicitudRetiroDto>
}

/** APROBADA o RECHAZADA. */
@Serializable
data class DecisionBody(val decision: String)
