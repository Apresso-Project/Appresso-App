package com.appresso.backend.tiemporeal;

/**
 * Qué ocurrió. Cada tipo viaja siempre por el mismo tópico.
 */
public enum TipoEvento {

	/** Se abrió una comanda (estado PENDIENTE: todavía no se envía a cocina). */
	COMANDA_CREADA(Destinos.COMANDAS),
	/**
	 * Cambiaron los productos de una comanda (RF-20, RF-21, 4.2.2): {@code itemsAgregados} trae lo que se
	 * añadió; si viene vacío, se quitó un producto. En ambos casos el total ya viene recalculado.
	 */
	COMANDA_MODIFICADA(Destinos.COMANDAS),
	/** La comanda cambió de estado: enviada a cocina, en preparación, lista o cerrada (RF-18, RF-25, RF-28). */
	COMANDA_ESTADO_CAMBIADO(Destinos.COMANDAS),
	/**
	 * La comanda se canceló (4.2.2, RF-63): queda CERRADA, la mesa se libera y el stock se devuelve.
	 * {@code estadoAnterior} dice en qué estado estaba. Cocina debe quitarla de su lista.
	 */
	COMANDA_CANCELADA(Destinos.COMANDAS),

	/** Se creó una categoría del catálogo (3.1.1). */
	CATEGORIA_CREADA(Destinos.CATALOGO),
	/**
	 * Una categoría cambió de nombre o de estado (3.1.1). Si quedó desactivada, el cliente debe
	 * ocultar todos sus productos del menú; si se reactivó, volver a mostrarlos.
	 */
	CATEGORIA_ACTUALIZADA(Destinos.CATALOGO),

	/** Se creó un producto. */
	PRODUCTO_CREADO(Destinos.CATALOGO),
	/** Cambió el nombre, la descripción, el precio, la categoría, la imagen, el umbral mínimo o si está activo. */
	PRODUCTO_ACTUALIZADO(Destinos.CATALOGO),
	/** Cambió la cantidad disponible (venta, ajuste manual) (RF-08). */
	EXISTENCIAS_ACTUALIZADAS(Destinos.CATALOGO);

	private final String destino;

	TipoEvento(String destino) {
		this.destino = destino;
	}

	public String destino() {
		return destino;
	}

}
