package com.appresso.backend.caja;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Cierre de la jornada de caja (6.5.1): totales de la jornada abierta y cierre con base y retiro.
 * Cajero y administrador, según {@code PoliticaPermisos}. Contrato en docs/api-cierre-jornada.md.
 */
@RestController
@RequestMapping("/api/jornadas")
public class JornadaController {

	private final CierreJornadaService cierre;

	public JornadaController(CierreJornadaService cierre) {
		this.cierre = cierre;
	}

	/** Totales de la jornada abierta, para revisarlos antes de cerrar. */
	@GetMapping("/actual")
	public ResumenJornadaRespuesta actual() {
		return cierre.resumenActual();
	}

	/** Cierra la jornada. 200 con el informe del cierre. */
	@PostMapping("/cierre")
	public CierreJornadaRespuesta cerrar(@Valid @RequestBody CierreJornadaSolicitud solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return cierre.cerrar(solicitud.jornadaId(), solicitud.baseSiguienteJornada(), solicitud.retiroExcedente(),
				yo.id());
	}

}
