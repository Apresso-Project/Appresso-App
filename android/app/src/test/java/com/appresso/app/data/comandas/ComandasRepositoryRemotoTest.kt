package com.appresso.app.data.comandas

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.ComandasApi
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Cada caso del contrato de mesas y comandas (docs/api-comandas.md) contra un servidor simulado. */
class ComandasRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var almacen: AlmacenSesionEnMemoria
    private lateinit var repositorio: ComandasRepository

    private val comandaJson = """
        {"id":12,"mesaId":3,"mesaNombre":"Mesa 3","meseroId":5,"clienteId":null,"estado":"PENDIENTE",
         "lineas":[
           {"id":1,"productoId":7,"productoNombre":"Latte","cantidad":2,"precioUnitario":6500.00,"subtotal":13000.00,
            "observaciones":"sin azúcar","agregadoDespuesDeEnvio":false},
           {"id":2,"productoId":9,"productoNombre":"Brownie","cantidad":1,"precioUnitario":"4500.50","subtotal":"4500.50",
            "observaciones":"  ","agregadoDespuesDeEnvio":false}],
         "subtotal":17500.50,"descuento":0.00,"total":17500.50,
         "fechaCreacion":"2026-11-26T15:00:00Z","fechaEnvio":null}
    """.trimIndent()

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.MESERO, "Ana")) }
        val retrofit = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
        repositorio = ComandasRepositoryRemoto(retrofit.create(ComandasApi::class.java))
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    @Test
    fun `confirmar envia un POST sin cuerpo y usa el estado de la respuesta`() = runTest {
        servidor.enqueue(json(200, comandaJson.replace("PENDIENTE", "ENVIADA")))

        val resultado = repositorio.confirmar(12) as ResultadoCatalogo.Exito

        val solicitud = servidor.takeRequest()
        assertEquals("POST", solicitud.method)
        assertEquals("/api/comandas/12/confirmar", solicitud.path)
        assertEquals(0L, solicitud.bodySize)
        assertEquals(EstadoComanda.ENVIADA, resultado.valor.estado)
    }

    @Test
    fun `el listado usa filtros opcionales y lee el resumen y total exacto`() = runTest {
        servidor.enqueue(json(200, "[]"))
        servidor.enqueue(
            json(
                200,
                """[
                  {"id":12,"mesaId":3,"mesaNombre":"Mesa 3","estado":"CERRADA","total":17500.50,"fechaCreacion":"2026-11-26T15:00:00Z"},
                  {"id":11,"mesaId":3,"mesaNombre":"Mesa 3","estado":"CERRADA","total":6000.00,"fechaCreacion":"2026-11-26T14:00:00Z"}
                ]""",
            ),
        )

        assertEquals(ResultadoCatalogo.Exito(emptyList<ComandaResumen>()), repositorio.listarDelDia(null, null))
        assertEquals("/api/comandas", servidor.takeRequest().path)
        val resultado = repositorio.listarDelDia(EstadoComanda.CERRADA, 3) as ResultadoCatalogo.Exito

        val solicitud = servidor.takeRequest()
        assertEquals("GET", solicitud.method)
        assertEquals("/api/comandas", solicitud.requestUrl?.encodedPath)
        assertEquals("CERRADA", solicitud.requestUrl?.queryParameter("estado"))
        assertEquals("3", solicitud.requestUrl?.queryParameter("mesaId"))
        assertEquals(
            listOf(
                ComandaResumen(12, 3, "Mesa 3", EstadoComanda.CERRADA, BigDecimal("17500.50")),
                ComandaResumen(11, 3, "Mesa 3", EstadoComanda.CERRADA, BigDecimal("6000.00")),
            ),
            resultado.valor,
        )
    }

    @Test
    fun `el aviso consulta listas para entrega sin filtros del dia`() = runTest {
        servidor.enqueue(
            json(
                200,
                """[{"id":12,"mesaId":3,"mesaNombre":"Mesa 3","estado":"LISTA","total":6000.00,
                    "fechaCreacion":"2026-11-26T14:00:00Z"}]""",
            ),
        )

        val resultado = repositorio.listarListasParaEntrega() as ResultadoCatalogo.Exito

        val solicitud = servidor.takeRequest()
        assertEquals("GET", solicitud.method)
        assertEquals("/api/comandas/listas", solicitud.path)
        assertEquals(listOf(ComandaResumen(12, 3, "Mesa 3", EstadoComanda.LISTA, BigDecimal("6000.00"))), resultado.valor)
    }

    @Test
    fun `vincular envia un PUT por documento y recibe puntos y recompensas`() = runTest {
        servidor.enqueue(
            json(
                200,
                """{"comandaId":12,"clienteId":7,"nombre":"Ana","apellido":"Pérez","puntos":20,
                   "recompensas":[{"id":8,"nombre":"Café gratis","descripcion":null,"tipo":"PRODUCTO_GRATIS",
                   "valor":0,"productoGratisId":5,"puntosMinimos":10,"costoPuntos":15}]}""",
            ),
        )

        val resultado = repositorio.vincularCliente(12, "AB12345") as ResultadoCatalogo.Exito

        val solicitud = servidor.takeRequest()
        assertEquals("PUT", solicitud.method)
        assertEquals("/api/comandas/12/cliente", solicitud.path)
        assertEquals("""{"documento":"AB12345"}""", solicitud.body.readUtf8())
        assertEquals(
            ClienteVinculado(7, "Ana", "Pérez", 20, listOf(RecompensaDisponible(8, "Café gratis", null, 15))),
            resultado.valor,
        )
    }

    @Test
    fun `distingue un cliente sin recompensas un documento no registrado y una comanda inexistente`() = runTest {
        servidor.enqueue(json(200, """{"comandaId":12,"clienteId":7,"nombre":"Ana","apellido":"Pérez","puntos":2,"recompensas":[]}"""))
        servidor.enqueue(json(404, """{"mensaje":"Cliente no encontrado"}"""))
        servidor.enqueue(json(404, """{"mensaje":"Comanda 12 no existe"}"""))

        val encontrado = repositorio.vincularCliente(12, "12345") as ResultadoCatalogo.Exito
        assertEquals(2, encontrado.valor?.puntos)
        assertEquals(emptyList<RecompensaDisponible>(), encontrado.valor?.recompensas)
        assertEquals(ResultadoCatalogo.Exito(null), repositorio.vincularCliente(12, "98765"))
        assertEquals(ResultadoCatalogo.NoEncontrado, repositorio.vincularCliente(12, "99999"))
    }

    // ---------------------------------------------------------------- mesas

    @Test
    fun `listar mesas usa GET api mesas con el token y traduce el estado`() = runTest {
        servidor.enqueue(
            json(
                200,
                """[{"id":1,"nombre":"Mesa 1","estado":"DISPONIBLE","comandaActivaId":null},{"id":2,"nombre":"Terraza","estado":"OCUPADA","comandaActivaId":12}]""",
            ),
        )

        val r = repositorio.listarMesas() as ResultadoCatalogo.Exito

        val pedido = servidor.takeRequest()
        assertEquals("GET", pedido.method)
        assertEquals("/api/mesas", pedido.path)
        assertEquals("Bearer tok.en.x", pedido.getHeader("Authorization"))
        assertEquals(listOf(Mesa(1, "Mesa 1", EstadoMesa.DISPONIBLE), Mesa(2, "Terraza", EstadoMesa.OCUPADA, 12)), r.valor)
        assertTrue(r.valor[0].disponible)
        assertFalse(r.valor[1].disponible)
    }

    @Test
    fun `una mesa con estado desconocido se muestra ocupada`() = runTest {
        servidor.enqueue(json(200, """[{"id":1,"nombre":"Mesa 1","estado":"RESERVADA"}]"""))

        val r = repositorio.listarMesas() as ResultadoCatalogo.Exito

        assertEquals(EstadoMesa.OCUPADA, r.valor[0].estado)
    }

    @Test
    fun `crear mesa envia POST api mesas con el nombre sin espacios y la devuelve disponible`() = runTest {
        servidor.enqueue(json(201, """{"id":4,"nombre":"Mesa 4","estado":"DISPONIBLE"}""").setHeader("Location", "/api/mesas/4"))

        val r = repositorio.crearMesa("  Mesa 4 ") as ResultadoCatalogo.Exito

        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/mesas", pedido.path)
        assertEquals("""{"nombre":"Mesa 4"}""", pedido.body.readUtf8())
        assertEquals(Mesa(4, "Mesa 4", EstadoMesa.DISPONIBLE), r.valor)
    }

    @Test
    fun `crear mesa con nombre repetido es conflicto con el campo nombre`() = runTest {
        servidor.enqueue(json(409, """{"mensaje":"Ya existe una mesa con ese nombre","campos":{"nombre":"Ya existe una mesa con ese nombre"}}"""))

        val r = repositorio.crearMesa("mesa 4") as ResultadoCatalogo.Conflicto

        assertEquals("Ya existe una mesa con ese nombre", r.campos["nombre"])
    }

    @Test
    fun `crear mesa con nombre vacio es dato invalido con el campo nombre`() = runTest {
        servidor.enqueue(json(400, """{"mensaje":"Revisa los datos ingresados.","campos":{"nombre":"El nombre es obligatorio"}}"""))

        val r = repositorio.crearMesa(" ") as ResultadoCatalogo.DatosInvalidos

        assertEquals("El nombre es obligatorio", r.campos["nombre"])
    }

    @Test
    fun `crear mesa con un rol distinto al administrador es sin permiso y no cierra la sesion`() = runTest {
        servidor.enqueue(json(403, """{"mensaje":"No tienes permiso para realizar esta acción."}"""))

        val r = repositorio.crearMesa("Mesa 9")

        assertEquals(ResultadoCatalogo.SinPermiso("No tienes permiso para realizar esta acción."), r)
        assertEquals("tok.en.x", almacen.sesion.value?.token)
    }

    @Test
    fun `un 401 es sesion invalida y cierra la sesion`() = runTest {
        servidor.enqueue(json(401, """{"mensaje":"Tu sesión no es válida o expiró."}"""))

        assertEquals(ResultadoCatalogo.SesionInvalida, repositorio.listarMesas())
        assertNull(almacen.sesion.value)
    }

    // Van en pruebas separadas a propósito: tras un DISCONNECT_AT_START, OkHttp puede reintentar la
    // petición por su cuenta (en Linux sí lo hace), y ese reintento se quedaría con la siguiente
    // respuesta encolada en el mismo servidor simulado.
    @Test
    fun `sin conexion no lanza excepciones`() = runTest {
        servidor.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertEquals(ResultadoCatalogo.SinConexion, repositorio.listarMesas())
    }

    @Test
    fun `un error del servidor no lanza excepciones`() = runTest {
        servidor.enqueue(json(500, "{}"))
        assertEquals(ResultadoCatalogo.ErrorDelServidor, repositorio.listarMesas())
    }

    // ---------------------------------------------------------------- comandas

    @Test
    fun `crear comanda envia la mesa y los productos y lee subtotales y total exactos`() = runTest {
        servidor.enqueue(json(201, comandaJson))

        val r = repositorio.crearComanda(
            NuevaComanda(
                mesaId = 3,
                items = listOf(ItemPedido(7, 2, " sin azúcar "), ItemPedido(9, 1)),
                totalEsperado = BigDecimal("17500.50"),
            ),
        ) as ResultadoCatalogo.Exito

        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/comandas", pedido.path)
        // clienteId y recompensaId nulos no se envían; las observaciones van sin espacios de los extremos.
        assertEquals(
            """{"mesaId":3,"items":[{"productoId":7,"cantidad":2,"observaciones":"sin azúcar"},{"productoId":9,"cantidad":1}],"totalEsperado":"17500.50"}""",
            pedido.body.readUtf8(),
        )
        val comanda = r.valor
        assertEquals(12L, comanda.id)
        assertEquals("Mesa 3", comanda.mesaNombre)
        assertEquals(EstadoComanda.PENDIENTE, comanda.estado)
        assertEquals(BigDecimal("13000.00"), comanda.lineas[0].subtotal)
        assertEquals(BigDecimal("4500.50"), comanda.lineas[1].precioUnitario)
        assertEquals("sin azúcar", comanda.lineas[0].observaciones)
        assertNull(comanda.lineas[1].observaciones)
        assertEquals(BigDecimal("17500.50"), comanda.subtotal)
        assertEquals(BigDecimal("0.00"), comanda.descuento)
        assertEquals(BigDecimal("17500.50"), comanda.total)
        assertEquals(comanda.subtotal, comanda.lineas.fold(BigDecimal.ZERO) { s, l -> s + l.subtotal })
    }

    @Test
    fun `crear comanda con descuento envia cliente y recompensa`() = runTest {
        servidor.enqueue(json(201, comandaJson))

        repositorio.crearComanda(NuevaComanda(3, listOf(ItemPedido(7, 1)), clienteId = 12, recompensaId = 4))

        assertEquals(
            """{"mesaId":3,"items":[{"productoId":7,"cantidad":1}],"clienteId":12,"recompensaId":4}""",
            servidor.takeRequest().body.readUtf8(),
        )
    }

    @Test
    fun `la comanda vacia es rechazada con 400 y el campo items`() = runTest {
        servidor.enqueue(json(400, """{"mensaje":"Revisa los datos ingresados.","campos":{"items":"La comanda debe tener al menos un producto"}}"""))

        val r = repositorio.crearComanda(NuevaComanda(3, emptyList())) as ResultadoCatalogo.DatosInvalidos

        assertEquals("La comanda debe tener al menos un producto", r.campos["items"])
    }

    @Test
    fun `mesa ocupada o sin stock es conflicto con el mensaje del servidor`() = runTest {
        servidor.enqueue(json(409, """{"mensaje":"La mesa ya tiene una comanda abierta"}"""))

        val r = repositorio.crearComanda(NuevaComanda(3, listOf(ItemPedido(7, 1)))) as ResultadoCatalogo.Conflicto

        assertEquals("La mesa ya tiene una comanda abierta", r.mensaje)
    }

    @Test
    fun `enviar a cocina usa PATCH estado con ENVIADA`() = runTest {
        servidor.enqueue(json(200, comandaJson.replace("\"PENDIENTE\"", "\"ENVIADA\"")))

        val r = repositorio.cambiarEstado(12, EstadoComanda.ENVIADA) as ResultadoCatalogo.Exito

        val pedido = servidor.takeRequest()
        assertEquals("PATCH", pedido.method)
        assertEquals("/api/comandas/12/estado", pedido.path)
        assertEquals("""{"estado":"ENVIADA"}""", pedido.body.readUtf8())
        assertEquals(EstadoComanda.ENVIADA, r.valor.estado)
    }

    @Test
    fun `una transicion no permitida es rechazada con 400`() = runTest {
        servidor.enqueue(json(400, """{"mensaje":"Transición no permitida: PENDIENTE → LISTA"}"""))

        val r = repositorio.cambiarEstado(12, EstadoComanda.LISTA) as ResultadoCatalogo.DatosInvalidos

        assertEquals("Transición no permitida: PENDIENTE → LISTA", r.mensaje)
    }

    @Test
    fun `consultar comanda usa GET y un 404 es no encontrado`() = runTest {
        servidor.enqueue(json(200, comandaJson))
        servidor.enqueue(json(404, """{"mensaje":"Comanda no encontrada"}"""))

        assertTrue(repositorio.consultarComanda(12) is ResultadoCatalogo.Exito)
        assertEquals("/api/comandas/12", servidor.takeRequest().path)
        assertEquals(ResultadoCatalogo.NoEncontrado, repositorio.consultarComanda(99))
    }

    @Test
    fun `un estado de comanda desconocido es error del servidor`() = runTest {
        servidor.enqueue(json(200, comandaJson.replace("\"PENDIENTE\"", "\"PERDIDA\"")))

        assertEquals(ResultadoCatalogo.ErrorDelServidor, repositorio.consultarComanda(12))
    }

    // ---------------------------------------------------------------- modificar y cancelar (4.2.2)

    @Test
    fun `agregar productos envia POST con solo los items nuevos y lee las lineas marcadas`() = runTest {
        servidor.enqueue(
            json(
                200,
                comandaJson.replace("\"PENDIENTE\"", "\"ENVIADA\"")
                    .replace("\"observaciones\":\"  \",\"agregadoDespuesDeEnvio\":false", "\"observaciones\":null,\"agregadoDespuesDeEnvio\":true"),
            ),
        )

        val r = repositorio.agregarProductos(12, listOf(ItemPedido(9, 1, "  "))) as ResultadoCatalogo.Exito

        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/comandas/12/productos", pedido.path)
        assertEquals("""{"items":[{"productoId":9,"cantidad":1}]}""", pedido.body.readUtf8())
        assertEquals(1L, r.valor.lineas[0].id)
        assertEquals(false, r.valor.lineas[0].agregadoDespuesDeEnvio)
        assertEquals(true, r.valor.lineas[1].agregadoDespuesDeEnvio)
    }

    @Test
    fun `agregar a una comanda cerrada es conflicto con el mensaje del servidor`() = runTest {
        servidor.enqueue(json(409, """{"mensaje":"La comanda ya está cerrada y no se puede modificar"}"""))

        val r = repositorio.agregarProductos(12, listOf(ItemPedido(7, 1))) as ResultadoCatalogo.Conflicto

        assertEquals("La comanda ya está cerrada y no se puede modificar", r.mensaje)
    }

    @Test
    fun `quitar una linea usa DELETE con el id de la linea`() = runTest {
        servidor.enqueue(json(200, comandaJson))
        servidor.enqueue(json(409, """{"mensaje":"La cocina ya empezó a preparar esta comanda: no se pueden quitar productos, solo agregar"}"""))
        servidor.enqueue(json(404, """{"mensaje":"Línea 99 no encontrada"}"""))

        assertTrue(repositorio.quitarLinea(12, 2) is ResultadoCatalogo.Exito)
        val pedido = servidor.takeRequest()
        assertEquals("DELETE", pedido.method)
        assertEquals("/api/comandas/12/lineas/2", pedido.path)
        assertTrue(repositorio.quitarLinea(12, 2) is ResultadoCatalogo.Conflicto)
        assertEquals(ResultadoCatalogo.NoEncontrado, repositorio.quitarLinea(12, 99))
    }

    @Test
    fun `cancelar envia POST con el motivo sin espacios y lee la comanda cerrada`() = runTest {
        servidor.enqueue(json(200, comandaJson.replace("\"PENDIENTE\"", "\"CERRADA\"")))
        servidor.enqueue(json(200, comandaJson.replace("\"PENDIENTE\"", "\"CERRADA\"")))

        val r = repositorio.cancelar(12, "  El cliente se fue ") as ResultadoCatalogo.Exito
        val pedido = servidor.takeRequest()
        assertEquals("POST", pedido.method)
        assertEquals("/api/comandas/12/cancelar", pedido.path)
        assertEquals("""{"motivo":"El cliente se fue"}""", pedido.body.readUtf8())
        assertEquals(EstadoComanda.CERRADA, r.valor.estado)

        // Sin motivo (o solo espacios) no se envía el campo.
        repositorio.cancelar(12, "   ")
        assertEquals("{}", servidor.takeRequest().body.readUtf8())
    }

    @Test
    fun `cancelar una comanda ya cerrada es conflicto y otro rol es sin permiso`() = runTest {
        servidor.enqueue(json(409, """{"mensaje":"La comanda ya está cerrada (pagada o cancelada)"}"""))
        servidor.enqueue(json(403, """{"mensaje":"No tienes permiso para realizar esta acción."}"""))

        assertTrue(repositorio.cancelar(12) is ResultadoCatalogo.Conflicto)
        assertTrue(repositorio.cancelar(12) is ResultadoCatalogo.SinPermiso)
    }
}
