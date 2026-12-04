package com.appresso.app.data.recompensas

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.RecompensasApi
import java.math.BigDecimal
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** SCRUM-159: el contrato de docs/api-recompensas.md contra un servidor HTTP simulado. */
class RecompensasRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var repositorio: RecompensasRepository

    private fun nivelJson(id: Long = 1, tipo: String = "DESCUENTO_PORCENTAJE", umbral: Int = 5, activa: Boolean = true) =
        """{"id":$id,"nombre":"10 % de descuento","descripcion":"Frecuentes","tipo":"$tipo","valor":10.00,""" +
            """"productoGratisId":null,"productoGratisNombre":null,"puntosMinimos":$umbral,"costoPuntos":5,""" +
            """"usoUnico":false,"activa":$activa,"vigenteDesde":null,"vigenteHasta":"2026-12-31"}"""

    private val datos = DatosNivel(
        nombre = "  10 % de descuento ",
        descripcion = "  ",
        tipo = TipoRecompensa.DESCUENTO_PORCENTAJE,
        valor = BigDecimal("10"),
        productoGratisId = 99,
        puntosMinimos = 5,
        costoPuntos = 5,
        usoUnico = false,
        activa = true,
        vigenteDesde = null,
        vigenteHasta = "2026-12-31",
    )

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        val almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.ADMINISTRADOR, "Admin")) }
        val retrofit = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
        repositorio = RecompensasRepositoryRemoto(retrofit.create(RecompensasApi::class.java))
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    @Test
    fun `listar pide todos los niveles y omite un tipo desconocido`() = runTest {
        servidor.enqueue(json(200, "[${nivelJson()},${nivelJson(id = 2, tipo = "NUEVO_TIPO", umbral = 9)}]"))

        val niveles = (repositorio.listarTodos() as ResultadoCatalogo.Exito).valor

        val pedido = servidor.takeRequest()
        assertEquals("/api/recompensas?todas=true", pedido.path)
        assertEquals("Bearer tok.en.x", pedido.getHeader("Authorization"))
        assertEquals(1, niveles.size)
        val n = niveles.single()
        assertEquals(TipoRecompensa.DESCUENTO_PORCENTAJE, n.tipo)
        assertEquals(0, BigDecimal("10").compareTo(n.valor))
        assertEquals(5, n.puntosMinimos)
        assertEquals("2026-12-31", n.vigenteHasta)
    }

    @Test
    fun `crear envia el nivel limpio sin producto si no es producto gratis`() = runTest {
        servidor.enqueue(json(201, nivelJson()))

        val r = repositorio.crear(datos)

        assertTrue(r is ResultadoCatalogo.Exito)
        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/recompensas", pedido.path)
        val cuerpo = Json.parseToJsonElement(pedido.body.readUtf8()).jsonObject
        assertEquals("10 % de descuento", cuerpo["nombre"]!!.jsonPrimitive.content)
        assertEquals("DESCUENTO_PORCENTAJE", cuerpo["tipo"]!!.jsonPrimitive.content)
        assertEquals("5", cuerpo["puntosMinimos"]!!.jsonPrimitive.content)
        assertEquals("5", cuerpo["costoPuntos"]!!.jsonPrimitive.content)
        assertEquals("2026-12-31", cuerpo["vigenteHasta"]!!.jsonPrimitive.content)
        assertFalse(cuerpo.containsKey("descripcion"))
        assertFalse(cuerpo.containsKey("productoGratisId"))
    }

    @Test
    fun `un umbral repetido es conflicto con el campo del servidor`() = runTest {
        servidor.enqueue(
            json(
                409,
                """{"mensaje":"Ya existe un nivel para este umbral de puntos.",""" +
                    """"campos":{"puntosMinimos":"Ya existe un nivel para este umbral de puntos."}}""",
            ),
        )

        val r = repositorio.crear(datos) as ResultadoCatalogo.Conflicto

        assertEquals("Ya existe un nivel para este umbral de puntos.", r.campos["puntosMinimos"])
    }

    @Test
    fun `editar activar y desactivar usan sus rutas`() = runTest {
        repeat(3) { servidor.enqueue(json(200, nivelJson(id = 7))) }

        repositorio.editar(7, datos)
        repositorio.desactivar(7)
        repositorio.activar(7)

        assertEquals("PUT /api/recompensas/7", servidor.takeRequest().let { "${it.method} ${it.path}" })
        assertEquals("POST /api/recompensas/7/desactivar", servidor.takeRequest().let { "${it.method} ${it.path}" })
        assertEquals("POST /api/recompensas/7/activar", servidor.takeRequest().let { "${it.method} ${it.path}" })
    }

    @Test
    fun `datos invalidos sin permiso y no encontrado`() = runTest {
        servidor.enqueue(json(400, """{"mensaje":"Revisa los datos del nivel.","campos":{"costoPuntos":"No"}}"""))
        servidor.enqueue(json(403, """{"mensaje":"No tienes permiso para realizar esta acción."}"""))
        servidor.enqueue(json(404, """{"mensaje":"La recompensa 7 no existe"}"""))

        assertEquals("No", (repositorio.crear(datos) as ResultadoCatalogo.DatosInvalidos).campos["costoPuntos"])
        assertTrue(repositorio.crear(datos) is ResultadoCatalogo.SinPermiso)
        assertEquals(ResultadoCatalogo.NoEncontrado, repositorio.activar(7))
    }

    // En su propia prueba, como en ComandasRepositoryRemotoTest: el corte solo se aplica a una
    // conexión nueva; si va después de otras respuestas, OkHttp reutiliza la conexión y no se corta.
    @Test
    fun `sin conexion no lanza excepciones`() = runTest {
        servidor.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        assertEquals(ResultadoCatalogo.SinConexion, repositorio.listarTodos())
    }
}
