package com.appresso.app.data.caja

import com.appresso.app.data.auth.CifradorSesion
import java.util.Base64
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AlmacenMovimientosCajaTest {
    @get:Rule
    val carpeta = TemporaryFolder()

    private val cifrador = CifradorSesion { SecretKeySpec(ByteArray(32), "AES") }
    private val intento = IntentoMovimiento("original", "50000.50", "2026-12-04T01:00:00Z", "Base de caja")

    @Test
    fun `otro token de la misma cuenta recupera el intento cifrado`() = runBlocking {
        val anterior = requireNotNull(almacen().paraCuenta(token(1, 100), TipoMovimiento.INGRESO))
        assertEquals(intento, anterior.conservar(intento))
        assertFalse(carpeta.root.listFiles()!!.single().readText().contains(intento.concepto))

        val nuevaSesion = requireNotNull(almacen().paraCuenta(token(1, 200), TipoMovimiento.INGRESO))
        assertEquals(intento, nuevaSesion.leer())
        assertEquals(intento, nuevaSesion.conservar(intento.copy(id = "otro")))

        nuevaSesion.resolver("otro")
        assertEquals(intento, anterior.leer())
        nuevaSesion.resolver(intento.id)
        assertNull(anterior.leer())
    }

    @Test
    fun `separa los intentos por cuenta servidor y tipo`() = runBlocking {
        val alm = almacen()
        requireNotNull(alm.paraCuenta(token(1, 100), TipoMovimiento.RETIRO)).conservar(intento)

        assertNull(requireNotNull(alm.paraCuenta(token(2, 100), TipoMovimiento.RETIRO)).leer())
        assertNull(requireNotNull(alm.paraCuenta(token(1, 100), TipoMovimiento.INGRESO)).leer())
        val otroServidor = almacen("https://otro.local")
        assertNull(requireNotNull(otroServidor.paraCuenta(token(1, 100), TipoMovimiento.RETIRO)).leer())
    }

    private fun almacen(servidor: String = "https://appresso.local") =
        AlmacenMovimientosCaja(carpeta.root.toPath(), cifrador, servidor)

    private fun token(id: Long, emision: Int): String {
        val contenido = """{"sub":"$id","iat":$emision}"""
        val codificado = Base64.getUrlEncoder().withoutPadding().encodeToString(contenido.toByteArray())
        return "header.$codificado.firma"
    }
}
