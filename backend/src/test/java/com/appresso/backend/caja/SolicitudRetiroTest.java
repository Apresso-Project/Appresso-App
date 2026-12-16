package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.auth.JwtService;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Solicitudes de retiro del cajero (6.3.2, RF-34, SCRUM-163) con la cadena de seguridad real. La caja
 * parte de 10000 en efectivo.
 */
@SpringBootTest
@Transactional
class SolicitudRetiroTest {

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired SolicitudRetiroRepository solicitudes;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired SaldoCajaService saldos;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		cajero = cuenta(Rol.CAJERO);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		Jornada jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);
	}

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private static String cuerpo(String valor, String motivo) {
		return cuerpo(valor, motivo, UUID.randomUUID().toString());
	}

	private static String cuerpo(String valor, String motivo, String operacion) {
		return "{\"valor\":\"%s\",\"motivo\":\"%s\",\"identificadorOperacion\":\"%s\"}"
				.formatted(valor, motivo, operacion);
	}

	private ResultActions solicitar(String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(post("/api/solicitudes-retiro").header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private void rechazada(String cuerpo, String campo, String mensaje) throws Exception {
		long antes = solicitudes.count();
		solicitar(cuerpo, cajero).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("Revisa los datos ingresados."))
				.andExpect(jsonPath("$.campos." + campo).value(mensaje));
		assertThat(solicitudes.count()).isEqualTo(antes);
	}

	@Test
	void quedaPendienteSinTocarElSaldoNiElLibro() throws Exception {
		long movimientosAntes = movimientos.count();

		String json = solicitar(cuerpo("4000.50", "  Compra de hielo  "), cajero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.estado").value("PENDIENTE"))
				.andExpect(jsonPath("$.valor").value(4000.5))
				.andExpect(jsonPath("$.motivo").value("Compra de hielo"))
				.andExpect(jsonPath("$.cajeroId").value(cajero.getId()))
				.andExpect(jsonPath("$.cajeroNombre").value(cajero.getNombre()))
				.andExpect(jsonPath("$.resueltaPorId").doesNotExist())
				.andExpect(jsonPath("$.fechaResolucion").doesNotExist())
				.andReturn().getResponse().getContentAsString();

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
		assertThat(movimientos.count()).isEqualTo(movimientosAntes);

		Number id = JsonPath.read(json, "$.id");
		SolicitudRetiro guardada = solicitudes.findById(id.longValue()).orElseThrow();
		assertThat(guardada.getEstado()).isEqualTo(EstadoSolicitudRetiro.PENDIENTE);
		assertThat(guardada.getFechaSolicitud()).isNotNull();
		assertThat(auditoria.findByEntidadAndEntidadIdOrderByFechaAscIdAsc("SolicitudRetiro", id.longValue()))
				.singleElement().satisfies(r -> {
					assertThat(r.getTipoOperacion()).isEqualTo("SOLICITUD_RETIRO_REGISTRADA");
					assertThat(r.getUsuario().getId()).isEqualTo(cajero.getId());
				});
	}

	@Test
	void puedePedirMasDeLoQueHayEnCaja() throws Exception {
		// El saldo se valida al aprobar: a esa hora puede haber entrado más efectivo.
		solicitar(cuerpo("50000", "Pago a proveedor"), cajero).andExpect(status().isCreated());
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
	}

	@Test
	void reenviarLaMismaSolicitudNoCreaOtra() throws Exception {
		String solicitud = cuerpo("8000", "Proveedor", UUID.randomUUID().toString());
		String primera = solicitar(solicitud, cajero).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long total = solicitudes.count();

		String segunda = solicitar(solicitud, cajero).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		assertThat(JsonPath.<Number>read(segunda, "$.id")).isEqualTo(JsonPath.<Number>read(primera, "$.id"));
		assertThat(solicitudes.count()).isEqualTo(total);
	}

	@Test
	void elMismoIdentificadorConOtrosDatosSeRechaza() throws Exception {
		String operacion = UUID.randomUUID().toString();
		solicitar(cuerpo("1000", "Proveedor", operacion), cajero).andExpect(status().isCreated());

		solicitar(cuerpo("2000", "Proveedor", operacion), cajero).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Ese identificador de operación ya se usó en otro movimiento."));
		solicitar(cuerpo("1000", "Proveedor", operacion), cuenta(Rol.CAJERO)).andExpect(status().isConflict());
	}

	@Test
	void losCamposVaciosOFueraDeLimiteSeRechazan() throws Exception {
		for (String vacio : List.of("{}", cuerpo("", "   ", ""))) {
			rechazada(vacio, "valor", "Ingresa el valor");
			rechazada(vacio, "motivo", "Ingresa el motivo");
			rechazada(vacio, "identificadorOperacion", "Falta el identificador de la operación");
		}
		rechazada(cuerpo("10.001", "Base"), "valor", "El valor admite hasta 12 enteros y 2 decimales");
		rechazada(cuerpo("10", "x".repeat(256)), "motivo", "El motivo no puede superar 255 caracteres");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1" })
	void unValorMenorOIgualACeroSeRechaza(String valor) throws Exception {
		rechazada(cuerpo(valor, "Proveedor"), "valor", "El valor debe ser mayor que cero");
	}

	@Test
	void elCajeroVeSoloLasSuyasYElAdministradorLasDeTodos() throws Exception {
		Usuario otroCajero = cuenta(Rol.CAJERO);
		solicitar(cuerpo("1000", "Mía"), cajero).andExpect(status().isCreated());
		solicitar(cuerpo("2000", "De otro"), otroCajero).andExpect(status().isCreated());

		mvc.perform(get("/api/solicitudes-retiro").header("Authorization", "Bearer " + jwt.generar(cajero)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].motivo").value("Mía"));

		String todas = mvc.perform(get("/api/solicitudes-retiro?estado=PENDIENTE")
						.header("Authorization", "Bearer " + jwt.generar(admin)))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
		List<String> motivos = JsonPath.read(todas, "$[*].motivo");
		assertThat(motivos).contains("Mía", "De otro");
	}

	@Test
	void unEstadoQueNoExisteResponde400() throws Exception {
		mvc.perform(get("/api/solicitudes-retiro?estado=OTRO").header("Authorization", "Bearer " + jwt.generar(admin)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("La solicitud no tiene un formato válido."));
	}

}
