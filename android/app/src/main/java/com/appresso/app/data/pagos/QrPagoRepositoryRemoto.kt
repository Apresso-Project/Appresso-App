package com.appresso.app.data.pagos

import com.appresso.app.data.remote.ClienteHttp
import com.appresso.app.data.remote.ErrorRespuesta
import com.appresso.app.data.remote.QrPagoApi
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Response

/**
 * Pide a `/api/caja/qr` la dirección del QR y descarga la imagen.
 *
 * La imagen se descarga con [clienteImagenes], que **no** lleva el token de la sesión: la dirección
 * puede ser de otro servidor y el token no debe salir del backend. Solo se aceptan direcciones HTTPS
 * ([exigirHttps]): una imagen sin cifrar podría cambiarse en la red por el QR de otra cuenta.
 */
class QrPagoRepositoryRemoto(
    private val api: QrPagoApi,
    clienteImagenes: OkHttpClient,
    private val exigirHttps: Boolean = true,
    private val tamanoMaximoBytes: Long = TAMANO_MAXIMO_QR_BYTES,
) : QrPagoRepository {

    private val clienteImagenes = clienteImagenes.newBuilder()
        .followSslRedirects(false)
        .build()

    override suspend fun consultar(): ResultadoQr {
        val respuesta = try {
            api.consultar()
        } catch (e: IOException) {
            return ResultadoQr.SinConexion
        } catch (e: SerializationException) {
            return ResultadoQr.ErrorDelServidor
        }
        return when {
            respuesta.isSuccessful -> {
                val cuerpo = respuesta.body() ?: return ResultadoQr.ErrorDelServidor
                val direccion = cuerpo.qrPagoUrl?.trim()?.takeIf { it.isNotEmpty() }
                if (!cuerpo.configurado || direccion == null) {
                    ResultadoQr.NoConfigurado
                } else {
                    descargar(direccion)?.let { ResultadoQr.Disponible(cuerpo.nombreEstablecimiento, it) }
                        ?: ResultadoQr.ImagenNoDisponible
                }
            }
            respuesta.code() == 401 -> ResultadoQr.SesionInvalida
            respuesta.code() == 403 -> ResultadoQr.SinPermiso(leerMensaje(respuesta))
            else -> ResultadoQr.ErrorDelServidor
        }
    }

    /** Los bytes de la imagen, o null si la dirección no es válida, no responde o es demasiado grande. */
    private suspend fun descargar(direccion: String): ByteArray? = withContext(Dispatchers.IO) {
        val url = direccion.toHttpUrlOrNull() ?: return@withContext null
        if (exigirHttps && !url.isHttps) return@withContext null
        try {
            clienteImagenes.newCall(Request.Builder().url(url).get().build()).execute().use { r ->
                val cuerpo = r.body
                if (!r.isSuccessful || cuerpo == null) return@use null
                if (cuerpo.contentLength() > tamanoMaximoBytes) return@use null
                cuerpo.byteStream().leerImagenQr(tamanoMaximoBytes)
            }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** El mensaje del servidor, o null si el cuerpo falta o no es JSON válido. */
    private fun leerMensaje(respuesta: Response<*>): String? =
        try {
            respuesta.errorBody()?.string()?.let { ClienteHttp.json.decodeFromString<ErrorRespuesta>(it).mensaje }
        } catch (e: SerializationException) {
            null
        } catch (e: IOException) {
            null
    }
}
