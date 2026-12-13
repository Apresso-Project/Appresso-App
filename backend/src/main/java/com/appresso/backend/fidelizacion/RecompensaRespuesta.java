package com.appresso.backend.fidelizacion;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un nivel de recompensa como lo ve la API (7.2.1). Contrato en docs/api-recompensas.md. */
public record RecompensaRespuesta(
		Long id,
		String nombre,
		String descripcion,
		TipoRecompensa tipo,
		BigDecimal valor,
		Long productoGratisId,
		String productoGratisNombre,
		int puntosMinimos,
		int costoPuntos,
		boolean usoUnico,
		boolean activa,
		LocalDate vigenteDesde,
		LocalDate vigenteHasta) {

	public static RecompensaRespuesta de(Recompensa r) {
		var producto = r.getProductoGratis();
		return new RecompensaRespuesta(r.getId(), r.getNombre(), r.getDescripcion(), r.getTipo(), r.getValor(),
				producto == null ? null : producto.getId(), producto == null ? null : producto.getNombre(),
				r.getPuntosMinimos(), r.getCostoPuntos(), r.isUsoUnico(), r.isActiva(), r.getVigenteDesde(),
				r.getVigenteHasta());
	}

}
