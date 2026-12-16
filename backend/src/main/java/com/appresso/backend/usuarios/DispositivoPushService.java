package com.appresso.backend.usuarios;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityNotFoundException;

/**
 * Teléfonos que reciben notificaciones push (RF-35). Un token FCM identifica una instalación de la app:
 * pertenece a la última cuenta que inició sesión en ese teléfono. Así, si un cajero inicia sesión en
 * el teléfono que usaba el administrador, deja de llegarle a ese teléfono lo que es del administrador.
 */
@Service
public class DispositivoPushService {

	private final DispositivoPushRepository dispositivos;
	private final UsuarioRepository usuarios;
	private final Clock reloj;

	public DispositivoPushService(DispositivoPushRepository dispositivos, UsuarioRepository usuarios, Clock reloj) {
		this.dispositivos = dispositivos;
		this.usuarios = usuarios;
		this.reloj = reloj;
	}

	/** Asocia el token a la cuenta de la sesión. Repetirlo no crea otro registro. */
	@Transactional
	public void registrar(String token, Long usuarioId) {
		Usuario usuario = usuarios.findById(usuarioId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + usuarioId + " no existe"));
		DispositivoPush dispositivo = dispositivos.findByTokenFcm(token.strip()).orElseGet(DispositivoPush::new);
		dispositivo.setTokenFcm(token.strip());
		dispositivo.setUsuario(usuario);
		dispositivo.setFechaRegistro(reloj.instant());
		dispositivos.save(dispositivo);
	}

	/** Da de baja el token si es de la cuenta de la sesión (al cerrar sesión). Si no existe, no pasa nada. */
	@Transactional
	public void darDeBaja(String token, Long usuarioId) {
		dispositivos.borrarTokenDe(token.strip(), usuarioId);
	}

}
