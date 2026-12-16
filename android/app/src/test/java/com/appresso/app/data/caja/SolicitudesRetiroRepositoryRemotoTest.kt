package com.appresso.app.data.caja

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.SolicitudesRetiroApi
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** El contrato de consulta y decisión de solicitudes (docs/api-solicitudes-retiro.md) contra un servidor simulado. */
class SolicitudesRetiroRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var repositorio: SolicitudesRetiroRepository

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        val almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.ADMINISTRADOR, "Laura")) }
        val retrofit = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
        repositorio = SolicitudesRetiroRepositoryRemoto(retrofit.create(SolicitudesRetiroApi::class.java))
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    private val aprobadaJson =
        """{"id":7,"valor":20000.50,"motivo":"Hielo","estado":"APROBADA","fechaSolicitud":"2026-12-06T19:30:00Z",""" +
            """"cajeroId":3,"cajeroNombre":"Carlos","resueltaPorId":1,"resueltaPorNombre":"Laura",""" +
            """"fechaResolucion":"2026-12-06T19:35:00Z","identificadorOperacion":"9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d"}"""

    private val aprobada = SolicitudRetiro(
        7, BigDecimal("20000.50"), "Hielo", EstadoSolicitud.APROBADA, Instant.parse("2026-12-06T19:30:00Z"),
        "Carlos", "Laura", Instant.parse("2026-12-06T19:35:00Z"),
    )

    @Test
    fun `la lista lee cada solicitud con sus datos de resolucion`() = runTest {
        servidor.enqueue(
            json(
                200,
                """[$aprobadaJson,{"id":8,"valor":1000,"motivo":"Otro","estado":"PENDIENTE",""" +
                    """"fechaSolicitud":"2026-12-06T20:00:00Z","cajeroId":3,"cajeroNombre":"Carlos",""" +
                    """"resueltaPorId":null,"resueltaPorNombre":null,"fechaResolucion":null}]""",
            ),
        )

        val r = repositorio.listar()

        assertEquals(
            ResultadoCatalogo.Exito(
                listOf(
                    aprobada,
                    SolicitudRetiro(8, BigDecimal("1000"), "Otro", EstadoSolicitud.PENDIENTE, Instant.parse("2026-12-06T20:00:00Z"), "Carlos"),
                ),
            ),
            r,
        )
        val pedido = servidor.takeRequest()
        assertEquals("GET /api/solicitudes-retiro", "${pedido.method} ${pedido.path}")
        assertEquals("Bearer tok.en.x", pedido.getHeader("Authorization"))
    }

    @Test
    fun `aprobar y rechazar envian la decision a la ruta de la solicitud`() = runTest {
        servidor.enqueue(json(200, aprobadaJson))
        servidor.enqueue(json(200, aprobadaJson.replace("APROBADA", "RECHAZADA")))

        assertEquals(ResultadoCatalogo.Exito(aprobada), repositorio.decidir(7, aprobar = true))
        repositorio.decidir(7, aprobar = false)

        val primero = servidor.takeRequest()
        assertEquals("PATCH /api/solicitudes-retiro/7/decision", "${primero.method} ${primero.path}")
        assertEquals("""{"decision":"APROBADA"}""", primero.body.readUtf8())
        assertEquals("""{"decision":"RECHAZADA"}""", servidor.takeRequest().body.readUtf8())
    }

    @Test
    fun `una solicitud ya resuelta llega como conflicto con el mensaje del servidor`() = runTest {
        servidor.enqueue(json(409, """{"mensaje":"Esta solicitud ya fue aprobada y no se puede cambiar."}"""))

        assertEquals(
            ResultadoCatalogo.Conflicto("Esta solicitud ya fue aprobada y no se puede cambiar.", emptyMap()),
            repositorio.decidir(7, aprobar = false),
        )
    }

    @Test
    fun `un estado desconocido se trata como respuesta ilegible`() = runTest {
        servidor.enqueue(json(200, "[" + aprobadaJson.replace("APROBADA", "OTRO") + "]"))

        assertEquals(ResultadoCatalogo.ErrorDelServidor, repositorio.listar())
    }
}
