package com.appresso.app.data.remote

import java.math.BigDecimal
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Niveles de recompensa (7.2.1). Contrato en docs/api-recompensas.md. Leer: administrador, mesero
 * y cliente; escribir y `todas=true`: solo administrador.
 */
interface RecompensasApi {

    @GET("api/recompensas")
    suspend fun listar(@Query("todas") todas: Boolean): Response<List<RecompensaDto>>

    @POST("api/recompensas")
    suspend fun crear(@Body datos: RecompensaBody): Response<RecompensaDto>

    @PUT("api/recompensas/{id}")
    suspend fun editar(@Path("id") id: Long, @Body datos: RecompensaBody): Response<RecompensaDto>

    @POST("api/recompensas/{id}/desactivar")
    suspend fun desactivar(@Path("id") id: Long): Response<RecompensaDto>

    @POST("api/recompensas/{id}/activar")
    suspend fun activar(@Path("id") id: Long): Response<RecompensaDto>
}

@Serializable
data class RecompensaDto(
    val id: Long,
    val nombre: String,
    val descripcion: String? = null,
    /** Texto: un tipo nuevo del servidor no rompe la lectura. */
    val tipo: String,
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val productoGratisId: Long? = null,
    val productoGratisNombre: String? = null,
    val puntosMinimos: Int,
    val costoPuntos: Int,
    val usoUnico: Boolean = false,
    val activa: Boolean = true,
    val vigenteDesde: String? = null,
    val vigenteHasta: String? = null,
)

@Serializable
data class RecompensaBody(
    val nombre: String,
    val descripcion: String? = null,
    val tipo: String,
    @Serializable(with = DineroSerializer::class) val valor: BigDecimal,
    val productoGratisId: Long? = null,
    val puntosMinimos: Int,
    val costoPuntos: Int,
    val usoUnico: Boolean,
    val activa: Boolean,
    val vigenteDesde: String? = null,
    val vigenteHasta: String? = null,
)
