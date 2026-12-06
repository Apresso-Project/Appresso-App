package com.appresso.app.data.remote

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT

/**
 * Registro del teléfono para notificaciones push (6.3.2, RF-35). Se usa con un Retrofit **sin** la
 * sesión automática: el token va explícito en [autorizacion], así la baja puede enviarse con la sesión
 * que se está cerrando, y un 401 aquí no cierra ninguna sesión. Respuestas: 204.
 */
interface DispositivosApi {

    @PUT("api/dispositivos-push")
    suspend fun registrar(@Body cuerpo: DispositivoBody, @Header("Authorization") autorizacion: String): Response<Unit>

    @POST("api/dispositivos-push/baja")
    suspend fun darDeBaja(@Body cuerpo: DispositivoBody, @Header("Authorization") autorizacion: String): Response<Unit>
}

@Serializable
data class DispositivoBody(val token: String)
