package com.appresso.backend.usuarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auth.JwtService;

/** Registro del teléfono para notificaciones push (6.3.2, RF-35, SCRUM-166). */
@SpringBootTest
@Transactional
class DispositivoPushTest {

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired DispositivoPushRepository dispositivos;
	@Autowired JwtService jwt;

	MockMvc mvc;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
	}

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		return usuarios.save(u);
	}

	private ResultActions enviar(String ruta, String token, Usuario quien, boolean registrar) throws Exception {
		var peticion = registrar ? put(ruta) : post(ruta);
		return mvc.perform(peticion.header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"));
	}

	@Test
	void registrarDosVecesNoDuplicaYElTelefonoEsDeLaUltimaCuentaQueInicioSesion() throws Exception {
		Usuario admin = cuenta(Rol.ADMINISTRADOR);
		Usuario cajero = cuenta(Rol.CAJERO);
		String token = "fcm-" + UUID.randomUUID();

		enviar("/api/dispositivos-push", token, admin, true).andExpect(status().isNoContent());
		enviar("/api/dispositivos-push", token, admin, true).andExpect(status().isNoContent());
		assertThat(dispositivos.findAll().stream().filter(d -> d.getTokenFcm().equals(token))).hasSize(1);
		assertThat(dispositivos.dispositivosDeRolActivo(Rol.ADMINISTRADOR))
				.extracting(DispositivoPush::getTokenFcm).contains(token);

		// El cajero inicia sesión en el mismo teléfono: deja de recibir lo del administrador.
		enviar("/api/dispositivos-push", token, cajero, true).andExpect(status().isNoContent());
		assertThat(dispositivos.findByTokenFcm(token).orElseThrow().getUsuario().getId()).isEqualTo(cajero.getId());
		assertThat(dispositivos.dispositivosDeRolActivo(Rol.ADMINISTRADOR))
				.extracting(DispositivoPush::getTokenFcm).doesNotContain(token);
	}

	@Test
	void soloSePuedeDarDeBajaElTelefonoPropio() throws Exception {
		Usuario admin = cuenta(Rol.ADMINISTRADOR);
		Usuario otro = cuenta(Rol.MESERO);
		String token = "fcm-" + UUID.randomUUID();
		enviar("/api/dispositivos-push", token, admin, true).andExpect(status().isNoContent());

		enviar("/api/dispositivos-push/baja", token, otro, false).andExpect(status().isNoContent());
		assertThat(dispositivos.findByTokenFcm(token)).isPresent();

		enviar("/api/dispositivos-push/baja", token, admin, false).andExpect(status().isNoContent());
		assertThat(dispositivos.findByTokenFcm(token)).isEmpty();
	}

	@Test
	void cualquierRolRegistraSuTelefonoPeroSinSesionNo() throws Exception {
		for (Rol rol : Rol.values()) {
			enviar("/api/dispositivos-push", "fcm-" + UUID.randomUUID(), cuenta(rol), true)
					.andExpect(status().isNoContent());
		}
		mvc.perform(put("/api/dispositivos-push").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"x\"}"))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void unTokenVacioSeRechaza() throws Exception {
		enviar("/api/dispositivos-push", "  ", cuenta(Rol.ADMINISTRADOR), true).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.token").value("Falta el token del dispositivo"));
	}

}
