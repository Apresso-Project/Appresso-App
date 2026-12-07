package com.appresso.backend.caja;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * QR de pago por transferencia (6.2.1, RF-40). Lo consultan mesero, cajero y administrador; solo el
 * administrador lo configura ({@code PoliticaPermisos}). Contrato en docs/api-qr-transferencia.md.
 */
@RestController
@RequestMapping("/api/caja/qr")
public class QrPagoController {

	private final QrPagoService servicio;

	public QrPagoController(QrPagoService servicio) {
		this.servicio = servicio;
	}

	/** Siempre 200: si falta configurarlo responde {@code configurado: false}. */
	@GetMapping
	public QrPagoRespuesta consultar() {
		return servicio.consultar();
	}

	@PutMapping
	public QrPagoRespuesta configurar(@Valid @RequestBody QrPagoSolicitud solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.configurar(solicitud.nombre(), solicitud.qrPagoUrl(), yo.id());
	}

}
