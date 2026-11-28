package com.appresso.backend.comandas;

/**
 * Un producto de una comanda tal como lo ve cocina (RF-24): nombre, cantidad y observaciones sin
 * recortar. {@code agregadoDespuesDeEnvio} lo resalta como «Agregado» (RF-21).
 *
 * <p>{@code id} es el de la línea; la app lo usa para saber qué es nuevo entre dos consultas (alerta de
 * 5.1.1). {@code eliminado} marca un producto quitado después del envío («Eliminado»): por ahora siempre
 * es {@code false}; quitar productos de una comanda enviada llega con la historia 4.2.2, y la app ya
 * muestra la marca cuando venga en {@code true}.</p>
 */
public record ItemCocinaRespuesta(
		Long id,
		Long productoId,
		String producto,
		int cantidad,
		String observaciones,
		boolean agregadoDespuesDeEnvio,
		boolean eliminado) {

	static ItemCocinaRespuesta de(DetalleComanda d) {
		return new ItemCocinaRespuesta(d.getId(), d.getProducto().getId(), d.getProducto().getNombre(),
				d.getCantidad(), d.getObservaciones(), d.isAgregadoDespuesDeEnvio(), false);
	}

}
