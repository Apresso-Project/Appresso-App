package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Jornada recién abierta (6.5.2, RF-49). {@code excedenteArrastrado} es el efectivo que había quedado
 * en caja además de la base; se anota como un ingreso de la jornada nueva.
 */
public record JornadaRespuesta(Long jornadaId, Instant fechaApertura, String abiertaPorNombre,
		BigDecimal saldoInicialEfectivo, BigDecimal excedenteArrastrado) {
}
