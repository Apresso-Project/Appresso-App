package com.appresso.app.data.pagos

import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Usa el QR incluido en el APK. Las compilaciones sin archivo usan la configuración del backend. */
internal class QrPagoRepositoryConImagenFija(
    private val abrirImagen: () -> InputStream,
    private val remoto: QrPagoRepository,
) : QrPagoRepository {

    override suspend fun consultar(): ResultadoQr {
        val imagenFija = withContext(Dispatchers.IO) {
            try {
                abrirImagen().use { it.leerImagenQr() }
                    ?.let { ResultadoQr.Disponible(nombreEstablecimiento = null, imagen = it) }
                    ?: ResultadoQr.ImagenNoDisponible
            } catch (e: FileNotFoundException) {
                null
            } catch (e: IOException) {
                ResultadoQr.ImagenNoDisponible
            }
        }
        return imagenFija ?: remoto.consultar()
    }
}
