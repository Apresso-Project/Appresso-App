package com.appresso.backend.comandas;

import java.util.EnumSet;
import java.util.Set;

import com.appresso.backend.usuarios.Rol;

/**
 * Quién puede mover una comanda a cada estado (RF-COMANDA-ESTADO, RF-25). Es la única fuente de
 * esta regla: {@link ComandaService} la consulta y {@code docs/api-comandas.md} la describe.
 *
 * <pre>
 * PENDIENTE → ENVIADA          mesero
 * ENVIADA → EN_PREPARACION     cocinero
 * EN_PREPARACION → LISTA       cocinero
 * </pre>
 * El administrador puede ejecutar estos avances. El cierre se realiza por pago o por cancelación.
 */
public final class PoliticaTransiciones {

	private PoliticaTransiciones() {
	}

	/** Roles autorizados para avanzar al destino por el cambio genérico de estado. */
	public static Set<Rol> rolesPara(EstadoComanda destino) {
		return switch (destino) {
			case PENDIENTE, CERRADA -> EnumSet.noneOf(Rol.class);
			case ENVIADA -> EnumSet.of(Rol.MESERO, Rol.ADMINISTRADOR);
			case EN_PREPARACION, LISTA -> EnumSet.of(Rol.COCINERO, Rol.ADMINISTRADOR);
		};
	}

	/** El estado al que se puede avanzar desde {@code actual}, o null si el avance requiere otro flujo. */
	public static EstadoComanda siguiente(EstadoComanda actual) {
		return switch (actual) {
			case PENDIENTE -> EstadoComanda.ENVIADA;
			case ENVIADA -> EstadoComanda.EN_PREPARACION;
			case EN_PREPARACION -> EstadoComanda.LISTA;
			case LISTA, CERRADA -> null;
		};
	}

	/**
	 * Valida la transición y el rol.
	 *
	 * @throws TransicionInvalidaException si se salta un estado, retrocede o el rol no corresponde
	 */
	public static void validar(EstadoComanda actual, EstadoComanda nuevo, Rol rol) {
		if (nuevo == EstadoComanda.CERRADA) {
			throw new TransicionInvalidaException("Para cerrar una comanda registra el pago o confirma la cancelación");
		}
		if (nuevo != siguiente(actual)) {
			throw new TransicionInvalidaException("Transición no permitida: " + actual + " → " + nuevo);
		}
		if (!rolesPara(nuevo).contains(rol)) {
			throw new TransicionInvalidaException("El rol " + rol + " no puede pasar la comanda a " + nuevo);
		}
	}

}
