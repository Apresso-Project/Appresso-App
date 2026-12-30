package com.appresso.backend.caja;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

	private final InformeCierreService informes;

	private final JornadaActualService apertura;

	public JornadaController(CierreJornadaService cierre, InformeCierreService informes,
			JornadaActualService apertura) {
		this.apertura = apertura;
		this.cierre = cierre;
		this.informes = informes;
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

	/** Informes de las jornadas cerradas, del más reciente al más antiguo (6.5.2). */
	@GetMapping("/informes")
	public List<InformeCierreRespuesta> informes() {
		return informes.listar();
	}

	@GetMapping("/{id}/informe")
	public InformeCierreRespuesta informe(@PathVariable Long id) {
		return informes.deJornada(id);
	}

	/** Abre una jornada con la base del cierre anterior (6.5.2). */
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public JornadaRespuesta abrir(@AuthenticationPrincipal UsuarioAutenticado yo) {
		return apertura.abrir(yo.id());
	}

}
