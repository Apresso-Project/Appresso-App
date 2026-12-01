package com.appresso.backend.comandas;

import java.math.BigDecimal;
import java.util.List;

import com.appresso.backend.fidelizacion.Recompensa;
import com.appresso.backend.fidelizacion.TipoRecompensa;

/** Datos necesarios para la ficha de fidelización de una comanda. */
public record VinculoClienteRespuesta(Long comandaId, Long clienteId, String nombre, String apellido, int puntos,
		List<RecompensaDisponible> recompensas) {

	public record RecompensaDisponible(Long id, String nombre, String descripcion, TipoRecompensa tipo, BigDecimal valor,
			Long productoGratisId, int puntosMinimos, int costoPuntos) {

		static RecompensaDisponible de(Recompensa recompensa) {
			return new RecompensaDisponible(recompensa.getId(), recompensa.getNombre(), recompensa.getDescripcion(),
					recompensa.getTipo(), recompensa.getValor(),
					recompensa.getProductoGratis() == null ? null : recompensa.getProductoGratis().getId(),
					recompensa.getPuntosMinimos(), recompensa.getCostoPuntos());
		}
	}
}
