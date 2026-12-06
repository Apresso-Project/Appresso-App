package com.appresso.backend.caja;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Solicitudes de retiro del cajero (6.3.2, RF-34 y RF-36). Quién usa cada ruta lo decide
 * {@code PoliticaPermisos}. Contrato en docs/api-solicitudes-retiro.md.
 */
@RestController
@RequestMapping("/api/solicitudes-retiro")
public class SolicitudRetiroController {

	private final SolicitudRetiroService servicio;

	public SolicitudRetiroController(SolicitudRetiroService servicio) {
		this.servicio = servicio;
	}

	/** 201 si se registró; 200 si era el reintento de una solicitud ya registrada (no crea otra). */
	@PostMapping
	public ResponseEntity<SolicitudRetiroRespuesta> solicitar(@Valid @RequestBody NuevaSolicitudRetiro cuerpo,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		SolicitudRetiroService.Resultado r = servicio.solicitar(cuerpo.valor(), cuerpo.motivo(),
				cuerpo.identificadorOperacion(), yo.id());
		return r.repetida() ? ResponseEntity.ok(r.solicitud()) : ResponseEntity.status(201).body(r.solicitud());
	}

	@GetMapping
	public List<SolicitudRetiroRespuesta> listar(@RequestParam(required = false) EstadoSolicitudRetiro estado,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.listar(estado, yo.id());
	}

	/** Solo el administrador. 409 si ya estaba resuelta o si el efectivo no alcanza para aprobarla. */
	@PatchMapping("/{id}/decision")
	public SolicitudRetiroRespuesta decidir(@PathVariable Long id, @Valid @RequestBody DecisionSolicitudRetiro cuerpo,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.decidir(id, cuerpo.decision(), yo.id());
	}

}
