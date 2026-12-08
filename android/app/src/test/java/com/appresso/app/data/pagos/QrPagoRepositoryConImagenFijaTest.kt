package com.appresso.app.data.pagos

import java.io.FileNotFoundException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class QrPagoRepositoryConImagenFijaTest {
    private var llamadasRemotas = 0
    private val remoto = object : QrPagoRepository {
        override suspend fun consultar(): ResultadoQr {
            llamadasRemotas++
            return ResultadoQr.NoConfigurado
        }
    }

    @Test
    fun `el archivo fijo tiene prioridad y se lee sin pedir una URL`() = runTest {
        val bytes = byteArrayOf(5, 8, 13)
        val repositorio = QrPagoRepositoryConImagenFija({ bytes.inputStream() }, remoto)

        val resultado = repositorio.consultar() as ResultadoQr.Disponible

        assertArrayEquals(bytes, resultado.imagen)
        assertEquals(0, llamadasRemotas)
    }

    @Test
    fun `si el archivo falta se consulta el backend`() = runTest {
        val repositorio = QrPagoRepositoryConImagenFija({ throw FileNotFoundException("qr_pago.png") }, remoto)

        assertEquals(ResultadoQr.NoConfigurado, repositorio.consultar())
        assertEquals(1, llamadasRemotas)
    }

    @Test
    fun `si el archivo existe pero esta vacio no se muestra otro QR`() = runTest {
        val repositorio = QrPagoRepositoryConImagenFija({ byteArrayOf().inputStream() }, remoto)

        assertEquals(ResultadoQr.ImagenNoDisponible, repositorio.consultar())
        assertEquals(0, llamadasRemotas)
    }
}
