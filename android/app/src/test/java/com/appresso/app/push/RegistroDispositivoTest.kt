package com.appresso.app.push

import com.appresso.app.data.remote.DispositivoBody
import com.appresso.app.data.remote.DispositivosApi
import java.io.IOException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

/** Registro del teléfono para avisos push (6.3.2, SCRUM-169), sin Firebase. */
class RegistroDispositivoTest {

    private class ApiFalsa : DispositivosApi {
        val llamadas = mutableListOf<Triple<String, String, String>>()
        var codigo = 204
        var falla = false

        override suspend fun registrar(cuerpo: DispositivoBody, autorizacion: String) = responder("registrar", cuerpo, autorizacion)

        override suspend fun darDeBaja(cuerpo: DispositivoBody, autorizacion: String) = responder("baja", cuerpo, autorizacion)

        private fun responder(accion: String, cuerpo: DispositivoBody, autorizacion: String): Response<Unit> {
            if (falla) throw IOException("Sin red")
            llamadas += Triple(accion, cuerpo.token, autorizacion)
            return if (codigo in 200..299) Response.success(codigo, Unit) else Response.error(codigo, "".toResponseBody())
        }
    }

    private val api = ApiFalsa()

    @Test
    fun `registra el token de firebase con la sesion actual`() = runTest {
        val registro = RegistroDispositivo(api, firebaseActivo = { true }, tokenFcm = { "fcm-123" })

        assertTrue(registro.registrar("jwt.sesion"))
        assertTrue(registro.darDeBaja("jwt.sesion"))

        assertEquals(
            listOf(Triple("registrar", "fcm-123", "Bearer jwt.sesion"), Triple("baja", "fcm-123", "Bearer jwt.sesion")),
            api.llamadas,
        )
    }

    @Test
    fun `un token nuevo de firebase se registra tal cual`() = runTest {
        val registro = RegistroDispositivo(api, firebaseActivo = { true }, tokenFcm = { "viejo" })

        registro.registrar("jwt.sesion", token = "nuevo")

        assertEquals("nuevo", api.llamadas.single().second)
    }

    @Test
    fun `sin firebase configurado no llama al backend`() = runTest {
        val registro = RegistroDispositivo(api, firebaseActivo = { false }, tokenFcm = { error("No se debe pedir") })

        assertFalse(registro.registrar("jwt.sesion"))
        assertTrue(api.llamadas.isEmpty())
    }

    @Test
    fun `sin red o con error del backend no lanza`() = runTest {
        val registro = RegistroDispositivo(api, firebaseActivo = { true }, tokenFcm = { "fcm-123" })

        api.falla = true
        assertFalse(registro.registrar("jwt.sesion"))
        api.falla = false
        api.codigo = 401
        assertFalse(registro.registrar("jwt.sesion"))
    }

    @Test
    fun `si firebase no entrega token no se registra nada`() = runTest {
        val registro = RegistroDispositivo(api, firebaseActivo = { true }, tokenFcm = { null })

        assertFalse(registro.registrar("jwt.sesion"))
        assertTrue(api.llamadas.isEmpty())
    }
}
