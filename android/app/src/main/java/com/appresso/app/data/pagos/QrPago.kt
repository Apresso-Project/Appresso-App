package com.appresso.app.data.pagos

import java.io.ByteArrayOutputStream
import java.io.InputStream

internal const val TAMANO_MAXIMO_QR_BYTES = 2L * 1024 * 1024

/**
 * Resultado de pedir el QR de pago por transferencia (6.2.1). Mostrar el QR no registra ningún pago:
 * el pago existe solo cuando se confirma con [PagosRepository.confirmar].
 */
sealed interface ResultadoQr {

    /** [imagen] son los bytes de la imagen (PNG, JPEG o WebP) tal como los sirve el establecimiento. */
    class Disponible(val nombreEstablecimiento: String?, val imagen: ByteArray) : ResultadoQr

    /** El administrador aún no registró el QR. */
    data object NoConfigurado : ResultadoQr

    /** La imagen del QR configurado es ilegible, demasiado grande o no se pudo obtener. */
    data object ImagenNoDisponible : ResultadoQr

    data object SinConexion : ResultadoQr

    data object SesionInvalida : ResultadoQr

    data class SinPermiso(val mensaje: String?) : ResultadoQr

    data object ErrorDelServidor : ResultadoQr
}

/** Consulta el QR del establecimiento. Nunca lanza por errores de red: los devuelve como [ResultadoQr]. */
interface QrPagoRepository {
    suspend fun consultar(): ResultadoQr
}

internal fun InputStream.leerImagenQr(tamanoMaximoBytes: Long = TAMANO_MAXIMO_QR_BYTES): ByteArray? {
    val salida = ByteArrayOutputStream()
    val bufer = ByteArray(8 * 1024)
    var total = 0L
    while (true) {
        val leidos = read(bufer)
        if (leidos < 0) break
        total += leidos
        if (total > tamanoMaximoBytes) return null
        salida.write(bufer, 0, leidos)
    }
    return salida.toByteArray().takeIf { it.isNotEmpty() }
}
