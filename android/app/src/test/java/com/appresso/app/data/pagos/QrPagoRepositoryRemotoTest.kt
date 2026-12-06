package com.appresso.app.data.pagos

import com.appresso.app.data.auth.AlmacenSesionEnMemoria
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.auth.Sesion
import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.QrPagoApi
import java.net.InetSocketAddress
import java.net.Proxy
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Contrato de `GET /api/caja/qr` (docs/api-qr-transferencia.md) y descarga de la imagen (SCRUM-153). */
class QrPagoRepositoryRemotoTest {

    private lateinit var servidor: MockWebServer
    private lateinit var api: QrPagoApi

    /** Bytes cualesquiera: la decodificación es de la pantalla. */
    private val imagen = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4)

    @Before
    fun iniciar() {
        servidor = MockWebServer()
        servidor.start()
        val almacen = AlmacenSesionEnMemoria().also { it.guardar(Sesion("tok.en.x", Rol.MESERO, "Leo")) }
        api = ClienteHttp.crearRetrofit(servidor.url("/").toString(), almacen, tiempoLimiteSegundos = 2)
            .create(QrPagoApi::class.java)
    }

    @After
    fun detener() {
        runCatching { servidor.shutdown() }
    }

    /** MockWebServer sirve por HTTP: salvo en la prueba de HTTPS, se desactiva esa exigencia. */
    private fun repositorio(exigirHttps: Boolean = false, maximo: Long = QrPagoRepositoryRemoto.TAMANO_MAXIMO_BYTES) =
        QrPagoRepositoryRemoto(api, ClienteHttp.crearCliente(tiempoLimiteSegundos = 2), exigirHttps, maximo)

    private fun json(codigo: Int, cuerpo: String) =
        MockResponse().setResponseCode(codigo).setHeader("Content-Type", "application/json").setBody(cuerpo)

    private fun qrConfigurado(url: String = servidor.url("/qr.png").toString()) =
        json(200, """{"configurado":true,"nombreEstablecimiento":"CaffeBar","qrPagoUrl":"$url"}""")

    private fun png(bytes: ByteArray = imagen) =
        MockResponse().setResponseCode(200).setHeader("Content-Type", "image/png").setBody(Buffer().write(bytes))

    @Test
    fun `con QR configurado devuelve la imagen y el nombre del establecimiento`() = runTest {
        servidor.enqueue(qrConfigurado())
        servidor.enqueue(png())

        val r = repositorio().consultar()

        val disponible = r as ResultadoQr.Disponible
        assertEquals("CaffeBar", disponible.nombreEstablecimiento)
        assertArrayEquals(imagen, disponible.imagen)
        val consulta = servidor.takeRequest()
        assertEquals("GET", consulta.method)
        assertEquals("/api/caja/qr", consulta.path)
        assertEquals("Bearer tok.en.x", consulta.getHeader("Authorization"))
    }

    @Test
    fun `la imagen se descarga sin el token de la sesion`() = runTest {
        servidor.enqueue(qrConfigurado())
        servidor.enqueue(png())

        repositorio().consultar()

        servidor.takeRequest()
        val descarga = servidor.takeRequest()
        assertEquals("/qr.png", descarga.path)
        assertNull(descarga.getHeader("Authorization"))
    }

    @Test
    fun `sin QR configurado avisa y no descarga nada`() = runTest {
        servidor.enqueue(json(200, """{"configurado":false,"nombreEstablecimiento":null,"qrPagoUrl":null}"""))

        assertEquals(ResultadoQr.NoConfigurado, repositorio().consultar())
        assertEquals(1, servidor.requestCount)
    }

    @Test
    fun `una direccion vacia cuenta como no configurado`() = runTest {
        servidor.enqueue(json(200, """{"configurado":true,"qrPagoUrl":"  "}"""))

        assertEquals(ResultadoQr.NoConfigurado, repositorio().consultar())
    }

    @Test
    fun `una imagen que no viaja por HTTPS no se descarga`() = runTest {
        servidor.enqueue(qrConfigurado())

        assertEquals(ResultadoQr.ImagenNoDisponible, repositorio(exigirHttps = true).consultar())
        assertEquals(1, servidor.requestCount)
    }

    @Test
    fun `el cliente de la imagen no sigue redirecciones que cambian de protocolo`() = runTest {
        val direccion = servidor.url("/qr.png")
        val otroProtocolo = direccion.newBuilder().scheme("https").build()
        servidor.enqueue(qrConfigurado(direccion.toString()))
        servidor.enqueue(MockResponse().setResponseCode(302).setHeader("Location", otroProtocolo))

        var conexiones = 0
        val cliente = ClienteHttp.crearCliente(tiempoLimiteSegundos = 2).newBuilder()
            .eventListener(object : EventListener() {
                override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
                    conexiones++
                }
            })
            .build()
        val repo = QrPagoRepositoryRemoto(api, cliente, exigirHttps = false)

        assertEquals(ResultadoQr.ImagenNoDisponible, repo.consultar())
        assertEquals(1, conexiones)
    }

    @Test
    fun `si la imagen no responde o no existe se avisa`() = runTest {
        servidor.enqueue(qrConfigurado())
        servidor.enqueue(MockResponse().setResponseCode(404))

        assertEquals(ResultadoQr.ImagenNoDisponible, repositorio().consultar())
    }

    @Test
    fun `una imagen demasiado grande se rechaza`() = runTest {
        servidor.enqueue(qrConfigurado())
        servidor.enqueue(png(ByteArray(64)))

        assertEquals(ResultadoQr.ImagenNoDisponible, repositorio(maximo = 32).consultar())
    }

    @Test
    fun `una direccion invalida se avisa como imagen no disponible`() = runTest {
        servidor.enqueue(qrConfigurado("no es una url"))

        assertEquals(ResultadoQr.ImagenNoDisponible, repositorio().consultar())
    }

    @Test
    fun `403 401 y 500 se traducen`() = runTest {
        servidor.enqueue(json(403, """{"mensaje":"No tienes permiso para realizar esta acción."}"""))
        val sinPermiso = repositorio().consultar()
        assertTrue(sinPermiso is ResultadoQr.SinPermiso)
        assertEquals("No tienes permiso para realizar esta acción.", (sinPermiso as ResultadoQr.SinPermiso).mensaje)

        servidor.enqueue(json(401, """{"mensaje":"Tu sesión no es válida o expiró."}"""))
        assertEquals(ResultadoQr.SesionInvalida, repositorio().consultar())

        servidor.enqueue(json(500, "{}"))
        assertEquals(ResultadoQr.ErrorDelServidor, repositorio().consultar())
    }

    @Test
    fun `sin servidor responde sin conexion`() = runTest {
        servidor.shutdown()

        assertEquals(ResultadoQr.SinConexion, repositorio().consultar())
    }
}
