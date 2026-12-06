package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auth.JwtService;
import com.appresso.backend.push.EnvioPush;
import com.appresso.backend.push.MensajePush;
import com.appresso.backend.push.ResultadoPush;
import com.appresso.backend.usuarios.DispositivoPushRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

/**
 * Aviso push al administrador cuando el cajero envía una solicitud de retiro (6.3.2, RF-35,
 * SCRUM-166). Sin {@code @Transactional}: el aviso sale después del commit, así que la solicitud tiene
 * que guardarse de verdad. Firebase se reemplaza por un {@link EnvioPush} simulado.
 */
@SpringBootTest
class AvisoSolicitudRetiroTest {

	/** El aviso debe salir del backend bastante antes de los 5 s de RNF-23. */
	private static final int ESPERA_MAXIMA_MS = 3000;

	@MockitoBean EnvioPush envio;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired DispositivoPushRepository dispositivos;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	String telefonoAdmin;
	String telefonoCajero;
	String telefonoAdminInactivo;

	@BeforeEach
	void preparar() throws Exception {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		when(envio.enviar(anyString(), any())).thenReturn(ResultadoPush.ENVIADO);
		admin = cuenta(Rol.ADMINISTRADOR, true);
		cajero = cuenta(Rol.CAJERO, true);
		Usuario inactivo = cuenta(Rol.ADMINISTRADOR, true);
		telefonoAdmin = registrarTelefono(admin);
		telefonoCajero = registrarTelefono(cajero);
		telefonoAdminInactivo = registrarTelefono(inactivo);
		inactivo.setActivo(false);
		usuarios.save(inactivo);
	}

	@AfterEach
	void olvidarTelefonos() {
		dispositivos.borrarToken(telefonoAdmin);
		dispositivos.borrarToken(telefonoCajero);
		dispositivos.borrarToken(telefonoAdminInactivo);
	}

	private Usuario cuenta(Rol rol, boolean activo) {
		Usuario u = new Usuario();
		u.setNombre("Aviso " + rol + " " + UUID.randomUUID().toString().substring(0, 6));
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		u.setActivo(activo);
		return usuarios.save(u);
	}

	private String registrarTelefono(Usuario quien) throws Exception {
		String token = "fcm-" + UUID.randomUUID();
		mvc.perform(put("/api/dispositivos-push").header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"" + token + "\"}"))
				.andExpect(status().isNoContent());
		return token;
	}

	private ResultActions solicitar(String valor, String motivo, String operacion) throws Exception {
		return mvc.perform(post("/api/solicitudes-retiro").header("Authorization", "Bearer " + jwt.generar(cajero))
				.contentType(MediaType.APPLICATION_JSON).content(
						"{\"valor\":\"%s\",\"motivo\":\"%s\",\"identificadorOperacion\":\"%s\"}"
								.formatted(valor, motivo, operacion)));
	}

	@Test
	void elAdministradorRecibeElAvisoConCajeroValorYMotivo() throws Exception {
		solicitar("20000", "Compra de hielo", UUID.randomUUID().toString()).andExpect(status().isCreated());

		ArgumentCaptor<MensajePush> mensaje = ArgumentCaptor.forClass(MensajePush.class);
		verify(envio, timeout(ESPERA_MAXIMA_MS)).enviar(eq(telefonoAdmin), mensaje.capture());
		MensajePush m = mensaje.getValue();
		assertThat(m.titulo()).isEqualTo("Solicitud de retiro");
		assertThat(m.cuerpo()).isEqualTo(cajero.getNombre() + " pide $20.000. Motivo: Compra de hielo");
		assertThat(m.canal()).isEqualTo(AvisoSolicitudRetiro.CANAL);
		assertThat(m.datos()).containsEntry("tipo", "SOLICITUD_RETIRO")
				.containsEntry("cajero", cajero.getNombre())
				.containsEntry("valor", "20000")
				.containsEntry("motivo", "Compra de hielo")
				.containsKeys("solicitudId", "fechaSolicitud", "enviadoEn");
	}

	@Test
	void noLesLlegaAlCajeroNiAUnAdministradorDesactivado() throws Exception {
		solicitar("1000", "Hielo", UUID.randomUUID().toString()).andExpect(status().isCreated());

		verify(envio, timeout(ESPERA_MAXIMA_MS)).enviar(eq(telefonoAdmin), any());
		verify(envio, never()).enviar(eq(telefonoCajero), any());
		verify(envio, never()).enviar(eq(telefonoAdminInactivo), any());
	}

	@Test
	void reenviarLaMismaSolicitudNoAvisaOtraVez() throws Exception {
		String operacion = UUID.randomUUID().toString();
		solicitar("1000", "Hielo", operacion).andExpect(status().isCreated());
		solicitar("1000", "Hielo", operacion).andExpect(status().isOk());

		verify(envio, after(1500).times(1)).enviar(eq(telefonoAdmin), any());
	}

	@Test
	void unaSolicitudRechazadaPorDatosInvalidosNoAvisa() throws Exception {
		solicitar("0", "Hielo", UUID.randomUUID().toString()).andExpect(status().isBadRequest());

		verify(envio, after(1000).never()).enviar(eq(telefonoAdmin), any());
	}

	@Test
	void unTelefonoQueFcmYaNoReconoceSeOlvida() throws Exception {
		when(envio.enviar(eq(telefonoAdmin), any())).thenReturn(ResultadoPush.TOKEN_INVALIDO);

		solicitar("1000", "Hielo", UUID.randomUUID().toString()).andExpect(status().isCreated());

		verify(envio, timeout(ESPERA_MAXIMA_MS)).enviar(eq(telefonoAdmin), any());
		// El borrado ocurre justo después del envío, en el mismo hilo.
		long limite = System.currentTimeMillis() + ESPERA_MAXIMA_MS;
		while (dispositivos.findByTokenFcm(telefonoAdmin).isPresent() && System.currentTimeMillis() < limite) {
			Thread.sleep(50);
		}
		assertThat(dispositivos.findByTokenFcm(telefonoAdmin)).isEmpty();
		assertThat(dispositivos.findByTokenFcm(telefonoCajero)).isPresent();
	}

	@Test
	void elFormatoDePesosEsElColombiano() {
		assertThat(AvisoSolicitudRetiro.pesos(new BigDecimal("20000.00"))).isEqualTo("$20.000");
		assertThat(AvisoSolicitudRetiro.pesos(new BigDecimal("1234567.5"))).isEqualTo("$1.234.567,50");
		assertThat(AvisoSolicitudRetiro.pesos(new BigDecimal("999"))).isEqualTo("$999");
	}

}
