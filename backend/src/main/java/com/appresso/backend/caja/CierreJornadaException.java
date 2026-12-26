package com.appresso.backend.caja;

import java.util.Map;

import org.springframework.http.HttpStatus;

/**
 * Un cierre de jornada que no se puede hacer (6.5.1). Lleva el código HTTP y, si el problema es de un
 * campo, el mensaje de cada campo para mostrarlo debajo de él.
 */
public class CierreJornadaException extends RuntimeException {

	static final String SIN_JORNADA_ABIERTA =
			"No hay una jornada abierta. Se abre sola con el primer cobro, ingreso o retiro.";
	static final String YA_CERRADA = "Esta jornada ya fue cerrada.";
	static final String EFECTIVO_INSUFICIENTE =
			"La base y el retiro suman más que el efectivo disponible en caja.";
	static final String RETIRO_SOLO_ADMINISTRADOR =
			"Solo el administrador retira efectivo al cerrar. Si necesitas retirar, envía una solicitud de retiro.";

	static final String ANTERIOR_ABIERTA = "Debes cerrar la jornada anterior antes de abrir una nueva.";

	/** 409: no se abre otra jornada mientras haya una abierta (6.5.2, RF-49). */
	static CierreJornadaException anteriorAbierta() {
		return new CierreJornadaException(HttpStatus.CONFLICT, ANTERIOR_ABIERTA, null);
	}

	private final HttpStatus estado;
	private final Map<String, String> campos;

	private CierreJornadaException(HttpStatus estado, String mensaje, Map<String, String> campos) {
		super(mensaje);
		this.estado = estado;
		this.campos = campos;
	}

	/** 404: no hay jornada abierta que mostrar. */
	static CierreJornadaException sinJornadaAbierta() {
		return new CierreJornadaException(HttpStatus.NOT_FOUND, SIN_JORNADA_ABIERTA, null);
	}

	/** 404: la jornada pedida no existe. */
	static CierreJornadaException noExiste(Long jornadaId) {
		return new CierreJornadaException(HttpStatus.NOT_FOUND, "Jornada " + jornadaId + " no existe", null);
	}

	/** 409: ya estaba cerrada (un segundo envío o dos dispositivos a la vez). */
	static CierreJornadaException yaCerrada() {
		return new CierreJornadaException(HttpStatus.CONFLICT, YA_CERRADA, null);
	}

	/** 409: base + retiro supera el efectivo disponible. Marca los campos que se enviaron. */
	static CierreJornadaException efectivoInsuficiente(boolean conRetiro) {
		Map<String, String> campos = conRetiro
				? Map.of("baseSiguienteJornada", EFECTIVO_INSUFICIENTE, "retiroExcedente", EFECTIVO_INSUFICIENTE)
				: Map.of("baseSiguienteJornada", EFECTIVO_INSUFICIENTE);
		return new CierreJornadaException(HttpStatus.CONFLICT, EFECTIVO_INSUFICIENTE, campos);
	}

	/** 403: el cajero intentó retirar al cerrar; debe usar una solicitud de retiro (RF-34). */
	static CierreJornadaException retiroSoloAdministrador() {
		return new CierreJornadaException(HttpStatus.FORBIDDEN, RETIRO_SOLO_ADMINISTRADOR,
				Map.of("retiroExcedente", RETIRO_SOLO_ADMINISTRADOR));
	}

	public HttpStatus getEstado() {
		return estado;
	}

	/** Puede ser {@code null}. */
	public Map<String, String> getCampos() {
		return campos;
	}

}
