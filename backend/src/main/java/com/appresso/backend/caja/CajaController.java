package com.appresso.backend.caja;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Consulta de saldos (RF-39) e ingresos de efectivo (RF-32). Solo el administrador, según
 * {@code PoliticaPermisos}. Contrato en docs/api-pagos.md.
 */
@RestController
@RequestMapping("/api/caja")
public class CajaController {

	private final SaldoCajaService saldos;
	private final MovimientoCajaService movimientos;

	public CajaController(SaldoCajaService saldos, MovimientoCajaService movimientos) {
		this.saldos = saldos;
		this.movimientos = movimientos;
	}

	@GetMapping("/saldos")
	public SaldosRespuesta saldos() {
		return saldos.saldos();
	}

	@PostMapping("/ingresos")
	@ResponseStatus(HttpStatus.CREATED)
	public MovimientoCajaRespuesta registrarIngreso(@Valid @RequestBody IngresoSolicitud solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return movimientos.registrarIngreso(solicitud.valor(), solicitud.fecha(), solicitud.concepto(), yo.id());
	}

}
