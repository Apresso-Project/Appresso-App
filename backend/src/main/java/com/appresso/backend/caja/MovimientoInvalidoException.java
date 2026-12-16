package com.appresso.backend.caja;

/** Un dato del movimiento de caja no es válido. Responde 400 y {@link #getCampo()} señala cuál. */
public class MovimientoInvalidoException extends RuntimeException {

	private final String campo;

	public MovimientoInvalidoException(String campo, String mensaje) {
		super(mensaje);
		this.campo = campo;
	}

	public String getCampo() {
		return campo;
	}

}
