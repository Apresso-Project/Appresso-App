package com.appresso.backend.comandas;

import java.math.BigDecimal;
import java.time.Instant;

/** Resumen de una comanda en el listado del día. */
public record ComandaResumenRespuesta(Long id, Long mesaId, String mesaNombre, EstadoComanda estado, BigDecimal total,
		Instant fechaCreacion) {
}
