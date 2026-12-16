package com.appresso.backend.caja;

/** La solicitud de retiro ya fue aprobada o rechazada y no puede cambiar (RF-36). Responde 409. */
public class SolicitudResueltaException extends RuntimeException {

	public SolicitudResueltaException(EstadoSolicitudRetiro estado) {
		super(estado == EstadoSolicitudRetiro.APROBADA ? "Esta solicitud ya fue aprobada y no se puede cambiar."
				: "Esta solicitud ya fue rechazada y no se puede cambiar.");
	}

}
