package com.appresso.app.data.caja

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.CajaApi
import com.appresso.app.data.remote.ClienteHttp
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
import org.junit.Before
import org.junit.Test

/** El contrato de ingresos y retiros (docs/api-pagos.md) contra un servidor HTTP simulado. */
class CajaRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var repositorio: CajaRepository

    private val operacion = "9a1c2b3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d"
    private val valor = BigDecimal("50000.50")

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        val almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.ADMINISTRADOR, "Laura")) }
        val retrofit = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
        repositorio = CajaRepositoryRemoto(retrofit.create(CajaApi::class.java))
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    private fun movimiento(tipo: String) =
        """{"id":31,"tipo":"$tipo","medio":"EFECTIVO","valor":50000.50,"fecha":"2026-12-03T15:00:00Z",""" +
            """"concepto":"Base","registradoPorId":1,"registradoPorNombre":"Laura","jornadaId":2,""" +
            """"identificadorOperacion":"$operacion"}"""

    private fun cuerpoEnviado(ruta: String): Map<String, String> {
        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals(ruta, pedido.path)
        assertEquals("Bearer tok.en.x", pedido.getHeader("Authorization"))
        return Json.parseToJsonElement(pedido.body.readUtf8()).jsonObject.mapValues { it.value.jsonPrimitive.content }
    }

    @Test
    fun `el saldo lee solo el efectivo sin perder exactitud`() = runTest {
        servidor.enqueue(
            json(200, """{"efectivo":62500.50,"transferencias":37500.00,"jornadaId":2,"calculadoEn":"2026-12-03T15:00:00Z"}"""),
        )

        assertEquals(ResultadoCatalogo.Exito(BigDecimal("62500.50")), repositorio.saldoEfectivo())
        val pedido = servidor.takeRequest()
        assertEquals("GET /api/caja/saldos", "${pedido.method} ${pedido.path}")
    }

    @Test
    fun `el ingreso envia valor fecha concepto e identificador`() = runTest {
        servidor.enqueue(json(201, movimiento("INGRESO")))

        val r = repositorio.registrarIngreso(valor, Instant.parse("2026-12-03T15:00:00Z"), "Base", operacion)

        assertEquals(ResultadoCatalogo.Exito(MovimientoCaja(31, valor, "Base", "Laura")), r)
        assertEquals(
            mapOf(
                "valor" to "50000.50",
                "fecha" to "2026-12-03T15:00:00Z",
                "concepto" to "Base",
                "identificadorOperacion" to operacion,
            ),
            cuerpoEnviado("/api/caja/ingresos"),
        )
    }

    @Test
    fun `el retiro usa su ruta no envia fecha y un 200 tambien es exito`() = runTest {
        servidor.enqueue(json(200, movimiento("RETIRO")))

        val r = repositorio.registrarRetiro(valor, "Base", operacion)

        assertEquals(ResultadoCatalogo.Exito(MovimientoCaja(31, valor, "Base", "Laura")), r)
        assertEquals(
            mapOf("valor" to "50000.50", "concepto" to "Base", "identificadorOperacion" to operacion),
            cuerpoEnviado("/api/caja/retiros"),
        )
    }

    @Test
    fun `la solicitud de retiro envia valor motivo e identificador y devuelve al cajero`() = runTest {
        servidor.enqueue(
            json(
                201,
                """{"id":7,"valor":50000.50,"motivo":"Compra de hielo","estado":"PENDIENTE",""" +
                    """"fechaSolicitud":"2026-12-06T19:30:00Z","cajeroId":3,"cajeroNombre":"Carlos",""" +
                    """"resueltaPorId":null,"resueltaPorNombre":null,"fechaResolucion":null,""" +
                    """"identificadorOperacion":"$operacion"}""",
            ),
        )

        val r = repositorio.solicitarRetiro(valor, "Compra de hielo", operacion)

        assertEquals(ResultadoCatalogo.Exito(MovimientoCaja(7, valor, "Compra de hielo", "Carlos")), r)
        assertEquals(
            mapOf("valor" to "50000.50", "motivo" to "Compra de hielo", "identificadorOperacion" to operacion),
            cuerpoEnviado("/api/solicitudes-retiro"),
        )
    }

    @Test
    fun `el historial pide la pagina y lee la trazabilidad de cada movimiento`() = runTest {
        servidor.enqueue(
            json(
                200,
                """{"movimientos":[{"id":41,"tipo":"RETIRO","medio":"EFECTIVO","valor":1000.00,""" +
                    """"concepto":"Hielo","fecha":"2026-12-06T20:05:00Z","jornadaId":2,"registradoPorId":3,""" +
                    """"registradoPorNombre":"Carlos","autorizadoPorId":1,"autorizadoPorNombre":"Laura",""" +
                    """"comandaId":null,"solicitudRetiroId":7},{"id":40,"tipo":"PAGO","medio":"TRANSFERENCIA",""" +
                    """"valor":35500,"concepto":"Pago de la comanda 12","fecha":"2026-12-06T20:00:00Z","jornadaId":2,""" +
                    """"registradoPorId":3,"registradoPorNombre":"Carlos","autorizadoPorId":null,""" +
                    """"autorizadoPorNombre":null,"comandaId":12,"solicitudRetiroId":null}],""" +
                    """"pagina":1,"tamano":30,"total":32,"hayMas":false}""",
            ),
        )

        val r = repositorio.historial(1)

        assertEquals(
            ResultadoCatalogo.Exito(
                PaginaHistorial(
                    listOf(
                        MovimientoHistorial(
                            41, TipoMovimientoCaja.RETIRO, MedioCaja.EFECTIVO, BigDecimal("1000.00"), "Hielo",
                            Instant.parse("2026-12-06T20:05:00Z"), "Carlos", "Laura", solicitudRetiroId = 7,
                        ),
                        MovimientoHistorial(
                            40, TipoMovimientoCaja.PAGO, MedioCaja.TRANSFERENCIA, BigDecimal("35500"),
                            "Pago de la comanda 12", Instant.parse("2026-12-06T20:00:00Z"), "Carlos", comandaId = 12,
                        ),
                    ),
                    hayMas = false,
                ),
            ),
            r,
        )
        val pedido = servidor.takeRequest()
        assertEquals("GET /api/caja/movimientos?pagina=1&tamano=30", "${pedido.method} ${pedido.path}")
    }

    @Test
    fun `los errores 400 y 409 conservan el problema de cada campo`() = runTest {
        servidor.enqueue(json(400, """{"mensaje":"Revisa","campos":{"valor":"Malo","concepto":"Falta"}}"""))
        servidor.enqueue(json(409, """{"mensaje":"Supera","campos":{"valor":"Supera"}}"""))

        assertEquals(
            ResultadoCatalogo.DatosInvalidos("Revisa", mapOf("valor" to "Malo", "concepto" to "Falta")),
            repositorio.registrarRetiro(valor, "Base", operacion),
        )
        assertEquals(
            ResultadoCatalogo.Conflicto("Supera", mapOf("valor" to "Supera")),
            repositorio.registrarRetiro(valor, "Base", operacion),
        )
    }

    @Test
    fun `403 respuesta ilegible y caida de red se traducen sin lanzar`() = runTest {
        servidor.enqueue(json(403, """{"mensaje":"No"}"""))
        servidor.enqueue(json(201, """{"esto":"no es un movimiento"}"""))
        servidor.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))

        assertEquals(ResultadoCatalogo.SinPermiso("No"), repositorio.registrarRetiro(valor, "Base", operacion))
        assertEquals(ResultadoCatalogo.ErrorDelServidor, repositorio.registrarRetiro(valor, "Base", operacion))
        assertEquals(ResultadoCatalogo.SinConexion, repositorio.registrarRetiro(valor, "Base", operacion))
    }
}
