package com.appresso.backend.caja;

/** El identificador de operación ya pertenece a otro movimiento con datos distintos. Responde 409. */
public class OperacionRepetidaException extends RuntimeException {

	public OperacionRepetidaException() {
		super("Ese identificador de operación ya se usó en otro movimiento.");
	}

}
