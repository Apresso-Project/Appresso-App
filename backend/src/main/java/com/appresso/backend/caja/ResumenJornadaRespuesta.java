package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Totales de la jornada abierta antes de cerrarla (6.5.1). {@code efectivoDisponible} es el efectivo
 * que hay en caja ahora: el máximo que pueden sumar la base y el retiro del cierre.
 */
public record ResumenJornadaRespuesta(
		Long jornadaId,
		Instant fechaApertura,
		String abiertaPorNombre,
		TotalesMedio efectivo,
		TotalesMedio transferencias,
		BigDecimal efectivoDisponible,
		Instant calculadoEn) {
}
