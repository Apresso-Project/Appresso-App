package com.appresso.app.data.remote

import com.appresso.app.data.auth.AlmacenSesion
import java.io.IOException
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/** Vincula la petición a la sesión que abrió el formulario. */
class TokenSesionSolicitud(val token: String)

/**
 * Pone el token de la sesión en cada petición y cierra la sesión cuando el backend la rechaza
 * (SCRUM-46, contrato en docs/api-auth.md y docs/permisos-por-rol.md).
 *
 * - Si hay sesión, agrega `Authorization: Bearer <token>`.
 * - Si el backend responde **401** (token vencido, alterado o cuenta desactivada), borra la sesión.
 *   Como `AppressoRaiz` observa el almacén, la app vuelve sola al login.
 * - Un **403** no cierra la sesión: el usuario sigue dentro y la pantalla muestra el mensaje.
 * - Las rutas públicas de la cuenta (`/api/auth/`: login, registro y recuperación de contraseña)
 *   no llevan token, y su 401 ("Credenciales inválidas") no toca la sesión: lo maneja su pantalla.
 */
class InterceptorSesion(private val almacen: AlmacenSesion) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (esPublica(original)) return chain.proceed(original)

        val token = almacen.sesion.value?.token
        val esperado = original.tag(TokenSesionSolicitud::class.java)
        if (esperado != null && esperado.token != token) {
            throw IOException("La sesión cambió antes de enviar la solicitud.")
        }
        val solicitud = if (token == null) {
            original
        } else {
            original.newBuilder().header(ENCABEZADO, "Bearer $token").build()
        }

        val respuesta = chain.proceed(solicitud)

        // Solo se borra la sesión con la que se hizo la petición: si mientras tanto el usuario
        // volvió a iniciar sesión, el 401 de un token viejo no debe sacarlo.
        if (respuesta.code == 401 && token != null && almacen.sesion.value?.token == token) {
            almacen.borrar()
        }
        return respuesta
    }

    private fun esPublica(solicitud: Request) = solicitud.url.encodedPath.contains(RUTAS_PUBLICAS)

    companion object {
        const val ENCABEZADO = "Authorization"
        const val RUTAS_PUBLICAS = "/api/auth/"
    }
}
