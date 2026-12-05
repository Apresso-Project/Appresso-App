package com.appresso.app.data.pagos

/**
 * Resultado de pedir el QR de pago por transferencia (6.2.1). Mostrar el QR no registra ningún pago:
 * el pago existe solo cuando se confirma con [PagosRepository.confirmar].
 */
sealed interface ResultadoQr {

    /** [imagen] son los bytes de la imagen (PNG, JPEG o WebP) tal como los sirve el establecimiento. */
    class Disponible(val nombreEstablecimiento: String?, val imagen: ByteArray) : ResultadoQr

    /** El administrador aún no registró el QR. */
    data object NoConfigurado : ResultadoQr

    /** Hay QR configurado, pero su imagen no se pudo descargar o no es segura (no es HTTPS). */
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
