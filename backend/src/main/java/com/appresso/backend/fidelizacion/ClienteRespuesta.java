package com.appresso.backend.fidelizacion;

/**
 * Lo que el personal ve de un cliente al buscarlo (RF-51, RF-57) y lo que el cliente ve de sí mismo
 * (RF-55): solo lo necesario para identificarlo y sus puntos. El celular, el correo y los datos del
 * consentimiento no salen de aquí (RNF-09).
 *
 * <p>{@code pedidosPagados} (7.2.2): cuántas comandas suyas se han pagado. En 0, la app muestra el
 * mensaje para animarlo a hacer su primer pedido; no basta con mirar los puntos, que pueden volver a
 * 0 tras un canje.</p>
 */
public record ClienteRespuesta(Long id, String nombre, String apellido, String documento, int puntos,
		long pedidosPagados) {

	public static ClienteRespuesta desde(Cliente c, long pedidosPagados) {
		return new ClienteRespuesta(c.getId(), c.getNombre(), c.getApellido(), c.getDocumento(), c.getPuntos(),
				pedidosPagados);
	}

}
