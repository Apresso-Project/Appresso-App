package com.appresso.backend.comandas;

/**
 * Un producto de una comanda tal como lo ve cocina (RF-24): nombre, cantidad y observaciones sin
 * recortar. {@code agregadoDespuesDeEnvio} lo resalta como «Agregado» y {@code eliminado} como
 * «Eliminado» (RF-21, 5.1.1): un producto eliminado ya no se prepara y no cuenta en la comanda.
 *
 * <p>{@code id} identifica el producto dentro de su grupo: el de la línea si está vigente y el de la
 * constancia si fue eliminado. Junto con {@code eliminado} sirve para saber qué es nuevo entre dos
 * consultas (la alerta de la app).</p>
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

	static ItemCocinaRespuesta de(ItemEliminadoComanda e) {
		return new ItemCocinaRespuesta(e.getId(), e.getProducto().getId(), e.getProducto().getNombre(),
				e.getCantidad(), e.getObservaciones(), false, true);
	}

}
