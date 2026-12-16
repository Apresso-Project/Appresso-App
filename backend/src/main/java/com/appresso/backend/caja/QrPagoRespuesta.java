package com.appresso.backend.caja;

/**
 * Respuesta de {@code GET /api/caja/qr} y {@code PUT /api/caja/qr} (6.2.1, RF-40).
 *
 * @param configurado false si el administrador aún no registró el QR; la app lo avisa y no muestra
 *   ningún código
 * @param nombreEstablecimiento nombre del local que se muestra junto al QR (null si no hay configuración)
 * @param qrPagoUrl dirección HTTPS de la imagen del QR de la cuenta de destino (null si no está configurado)
 */
public record QrPagoRespuesta(boolean configurado, String nombreEstablecimiento, String qrPagoUrl) {

	static QrPagoRespuesta de(ConfiguracionEstablecimiento configuracion) {
		if (configuracion == null) {
			return new QrPagoRespuesta(false, null, null);
		}
		String url = configuracion.getQrPagoUrl();
		boolean configurado = url != null && !url.isBlank();
		return new QrPagoRespuesta(configurado, configuracion.getNombre(), configurado ? url.trim() : null);
	}

}
