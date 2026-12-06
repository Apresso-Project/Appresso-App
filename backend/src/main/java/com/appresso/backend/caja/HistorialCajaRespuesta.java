package com.appresso.backend.caja;

import java.util.List;

/**
 * Una página del historial de caja, del movimiento más reciente al más antiguo (6.3.2, RF-37).
 * {@code hayMas} indica si existe la página siguiente.
 */
public record HistorialCajaRespuesta(
		List<MovimientoHistorialRespuesta> movimientos,
		int pagina,
		int tamano,
		long total,
		boolean hayMas) {
}
