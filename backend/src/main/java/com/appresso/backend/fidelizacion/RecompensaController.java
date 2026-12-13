package com.appresso.backend.fidelizacion;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;
import com.appresso.backend.usuarios.Rol;

import jakarta.validation.Valid;

/**
 * Niveles de recompensa (RF-54, RF-60, 7.2.1). {@code PoliticaPermisos}: leer, administrador,
 * mesero y cliente; crear, editar, activar y desactivar, solo administrador. Contrato en
 * docs/api-recompensas.md.
 */
@RestController
@RequestMapping("/api/recompensas")
public class RecompensaController {

	private final RecompensaService servicio;

	public RecompensaController(RecompensaService servicio) {
		this.servicio = servicio;
	}

	/** Por defecto, los activos y vigentes. {@code ?todas=true} incluye el resto y es solo del administrador. */
	@GetMapping
	public List<RecompensaRespuesta> listar(@RequestParam(defaultValue = "false") boolean todas,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		if (todas && yo.rol() != Rol.ADMINISTRADOR) {
			throw new AccessDeniedException("Solo el administrador ve los niveles desactivados");
		}
		return servicio.listar(todas);
	}

	@GetMapping("/{id}")
	public RecompensaRespuesta obtener(@PathVariable Long id, @AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.obtener(id, yo.rol() == Rol.ADMINISTRADOR);
	}

	/** "Guardar nivel" (RF-54). */
	@PostMapping
	public ResponseEntity<RecompensaRespuesta> crear(@Valid @RequestBody RecompensaRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		RecompensaRespuesta creada = servicio.crear(solicitud, yo.id());
		return ResponseEntity.created(URI.create("/api/recompensas/" + creada.id())).body(creada);
	}

	@PutMapping("/{id}")
	public RecompensaRespuesta editar(@PathVariable Long id, @Valid @RequestBody RecompensaRequest solicitud,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.editar(id, solicitud, yo.id());
	}

	@PostMapping("/{id}/desactivar")
	public RecompensaRespuesta desactivar(@PathVariable Long id, @AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.desactivar(id, yo.id());
	}

	@PostMapping("/{id}/activar")
	public RecompensaRespuesta activar(@PathVariable Long id, @AuthenticationPrincipal UsuarioAutenticado yo) {
		return servicio.activar(id, yo.id());
	}

}
