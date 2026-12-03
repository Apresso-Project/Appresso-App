package com.appresso.backend.tiemporeal;

import java.math.BigDecimal;
import java.util.List;

/**
 * Datos de un evento de comanda. Es una foto resumida: para ver todo el detalle
 * el cliente consulta la API REST.
 *
 * @param comandaId        id de la comanda
 * @param mesaId           id de la mesa
 * @param estado           estado actual (nombre de EstadoComanda: PENDIENTE, ENVIADA, EN_PREPARACION, LISTA, CERRADA)
 * @param estadoAnterior   estado previo; en COMANDA_ESTADO_CAMBIADO y COMANDA_CANCELADA, en otro caso null
 * @param total            total actual de la comanda
 * @param itemsAgregados   solo en COMANDA_MODIFICADA: lo que se añadió (cocina lo resalta, RF-21); en otro caso vacío
 * @param itemsEliminados  solo en COMANDA_MODIFICADA: lo que se quitó (cocina lo marca «Eliminado», 5.1.1); en otro
 *                         caso vacío. Mismo formato que {@code itemsAgregados}.
 */
public record ComandaEventoDatos(
		Long comandaId,
		Long mesaId,
		String estado,
		String estadoAnterior,
		BigDecimal total,
		List<ItemAgregado> itemsAgregados,
		List<ItemAgregado> itemsEliminados) {

	public ComandaEventoDatos {
		itemsAgregados = itemsAgregados == null ? List.of() : List.copyOf(itemsAgregados);
		itemsEliminados = itemsEliminados == null ? List.of() : List.copyOf(itemsEliminados);
	}

	/** Evento sin productos eliminados (creación, cambio de estado o producto agregado). */
	public ComandaEventoDatos(Long comandaId, Long mesaId, String estado, String estadoAnterior, BigDecimal total,
			List<ItemAgregado> itemsAgregados) {
		this(comandaId, mesaId, estado, estadoAnterior, total, itemsAgregados, List.of());
	}

	/** Un producto añadido o quitado de una comanda (producto, cantidad y observaciones). */
	public record ItemAgregado(Long productoId, int cantidad, String observaciones) {
	}

}
