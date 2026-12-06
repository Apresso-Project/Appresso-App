package com.appresso.backend.usuarios;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.appresso.backend.seguridad.UsuarioAutenticado;

import jakarta.validation.Valid;

/**
 * Registro del teléfono para notificaciones push (6.3.2, RF-35). Cualquier cuenta con sesión registra
 * el suyo; qué notificaciones recibe depende de su rol. Contrato en docs/api-solicitudes-retiro.md.
 */
@RestController
@RequestMapping("/api/dispositivos-push")
public class DispositivoPushController {

	private final DispositivoPushService servicio;

	public DispositivoPushController(DispositivoPushService servicio) {
		this.servicio = servicio;
	}

	/** 204. Se llama al iniciar sesión y cada vez que FCM entrega un token nuevo. */
	@PutMapping
	public ResponseEntity<Void> registrar(@Valid @RequestBody RegistroDispositivoPush cuerpo,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		servicio.registrar(cuerpo.token(), yo.id());
		return ResponseEntity.noContent().build();
	}

	/** 204. Se llama al cerrar sesión, con el token de la sesión que se cierra. */
	@PostMapping("/baja")
	public ResponseEntity<Void> darDeBaja(@Valid @RequestBody RegistroDispositivoPush cuerpo,
			@AuthenticationPrincipal UsuarioAutenticado yo) {
		servicio.darDeBaja(cuerpo.token(), yo.id());
		return ResponseEntity.noContent().build();
	}

}
