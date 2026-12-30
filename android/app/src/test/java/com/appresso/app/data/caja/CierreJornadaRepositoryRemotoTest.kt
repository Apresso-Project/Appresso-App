package com.appresso.app.data.caja

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.JornadasApi
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test

/** El contrato del cierre de jornada (docs/api-cierre-jornada.md) contra un servidor HTTP simulado (SCRUM-181). */
class CierreJornadaRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var repositorio: CierreJornadaRepository

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        val almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.CAJERO, "Ana")) }
        val retrofit = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
        repositorio = CierreJornadaRepositoryRemoto(retrofit.create(JornadasApi::class.java))
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    private val efectivo = """{"saldoInicial":10000.00,"ingresos":7000.00,"egresos":3000.00,"saldoFinal":14000.00}"""
    private val transferencias = """{"saldoInicial":0,"ingresos":4000.50,"egresos":0,"saldoFinal":4000.50}"""

    @Test
    fun `la jornada actual lee los totales sin perder exactitud`() = runTest {
        servidor.enqueue(
            json(
                200,
                """{"jornadaId":7,"fechaApertura":"2026-12-14T12:00:00Z","abiertaPorNombre":"Laura",""" +
                    """"efectivo":$efectivo,"transferencias":$transferencias,"efectivoDisponible":14000.00,""" +
                    """"calculadoEn":"2026-12-14T20:00:00Z"}""",
            ),
        )

        val r = repositorio.jornadaActual()

        assertEquals(
            ResultadoCatalogo.Exito(
                ResumenJornada(
                    jornadaId = 7,
                    fechaApertura = Instant.parse("2026-12-14T12:00:00Z"),
                    abiertaPor = "Laura",
                    efectivo = TotalesMedio(BigDecimal("10000.00"), BigDecimal("7000.00"), BigDecimal("3000.00"), BigDecimal("14000.00")),
                    transferencias = TotalesMedio(BigDecimal("0"), BigDecimal("4000.50"), BigDecimal("0"), BigDecimal("4000.50")),
                    efectivoDisponible = BigDecimal("14000.00"),
                ),
            ),
            r,
        )
        val pedido = servidor.takeRequest()
        assertEquals("GET /api/jornadas/actual", "${pedido.method} ${pedido.path}")
        assertEquals("Bearer tok.en.x", pedido.getHeader("Authorization"))
    }

    @Test
    fun `sin jornada abierta el 404 es un exito vacio`() = runTest {
        servidor.enqueue(json(404, """{"mensaje":"No hay una jornada abierta."}"""))

        assertEquals(ResultadoCatalogo.Exito(null), repositorio.jornadaActual())
    }

    @Test
    fun `el cierre envia jornada base y retiro y lee el informe`() = runTest {
        servidor.enqueue(json(200, cierre(retiro = "10000.00", excedente = "0.00")))

        val r = repositorio.cerrar(7, BigDecimal("4000.00"), BigDecimal("10000.00"))

        assertEquals(BigDecimal("10000.00"), (r as ResultadoCatalogo.Exito).valor.retiro)
        assertEquals(Instant.parse("2026-12-15T03:00:00Z"), r.valor.fechaCierre)
        assertEquals("Ana", r.valor.cerradaPor)
        val pedido = servidor.takeRequest()
        assertEquals("POST /api/jornadas/cierre", "${pedido.method} ${pedido.path}")
        val cuerpo = Json.parseToJsonElement(pedido.body.readUtf8()).jsonObject.mapValues { it.value.jsonPrimitive.content }
        assertEquals(
            mapOf("jornadaId" to "7", "baseSiguienteJornada" to "4000.00", "retiroExcedente" to "10000.00"),
            cuerpo,
        )
    }

    @Test
    fun `sin retiro o con retiro cero no envia el campo`() = runTest {
        servidor.enqueue(json(200, cierre(retiro = "0", excedente = "10000.00")))
        servidor.enqueue(json(200, cierre(retiro = "0", excedente = "10000.00")))

        repositorio.cerrar(7, BigDecimal("4000"), null)
        repositorio.cerrar(7, BigDecimal("4000"), BigDecimal.ZERO)

        repeat(2) {
            val cuerpo = Json.parseToJsonElement(servidor.takeRequest().body.readUtf8()).jsonObject
            assertFalse(cuerpo.toString(), "retiroExcedente" in cuerpo)
        }
    }

    @Test
    fun `los rechazos conservan el mensaje y los campos y una caida de red no lanza`() = runTest {
        servidor.enqueue(
            json(409, """{"mensaje":"Supera","campos":{"baseSiguienteJornada":"Supera","retiroExcedente":"Supera"}}"""),
        )
        servidor.enqueue(json(409, """{"mensaje":"Esta jornada ya fue cerrada."}"""))
        servidor.enqueue(json(403, """{"mensaje":"Solo el administrador retira","campos":{"retiroExcedente":"x"}}"""))
        servidor.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        assertEquals(
            ResultadoCatalogo.Conflicto("Supera", mapOf("baseSiguienteJornada" to "Supera", "retiroExcedente" to "Supera")),
            repositorio.cerrar(7, BigDecimal.ONE, BigDecimal.ONE),
        )
        assertEquals(
            ResultadoCatalogo.Conflicto("Esta jornada ya fue cerrada.", emptyMap()),
            repositorio.cerrar(7, BigDecimal.ONE, null),
        )
        assertEquals(
            ResultadoCatalogo.SinPermiso("Solo el administrador retira"),
            repositorio.cerrar(7, BigDecimal.ONE, BigDecimal.ONE),
        )
        assertEquals(ResultadoCatalogo.SinConexion, repositorio.cerrar(7, BigDecimal.ONE, null))
    }

    private fun cierre(retiro: String, excedente: String) =
        """{"jornadaId":7,"fechaApertura":"2026-12-14T12:00:00Z","fechaCierre":"2026-12-15T03:00:00Z",""" +
            """"cerradaPorId":4,"cerradaPorNombre":"Ana","efectivo":$efectivo,"transferencias":$transferencias,""" +
            """"efectivoDisponible":14000.00,"baseSiguienteJornada":4000.00,"retiroExcedente":$retiro,""" +
            """"excedenteEnCaja":$excedente}"""
}
