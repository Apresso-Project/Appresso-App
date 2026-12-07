package com.appresso.backend.caja;

/** El retiro supera el efectivo que hay en caja. Responde 409. */
public class SaldoInsuficienteException extends RuntimeException {

	public SaldoInsuficienteException() {
		super("El retiro supera el efectivo disponible en caja.");
	}

}
