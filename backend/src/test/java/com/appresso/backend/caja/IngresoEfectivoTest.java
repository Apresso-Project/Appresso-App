package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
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

/** Registro de ingresos de efectivo (6.3.1, RF-32) con la cadena de seguridad real. */
@SpringBootTest
@Transactional
class IngresoEfectivoTest {

	private static final String FECHA = "2026-01-15T15:00:00Z";

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired MovimientoCajaService servicio;
	@Autowired SaldoCajaService saldos;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Jornada jornada;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		jornada = new Jornada();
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

	private static String cuerpo(String valor, String fecha, String concepto) {
		return cuerpo(valor, fecha, concepto, UUID.randomUUID().toString());
	}

	private static String cuerpo(String valor, String fecha, String concepto, String operacion) {
		return "{\"valor\":\"%s\",\"fecha\":\"%s\",\"concepto\":\"%s\",\"identificadorOperacion\":\"%s\"}"
				.formatted(valor, fecha, concepto, operacion);
	}

	private ResultActions ingresar(String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(post("/api/caja/ingresos").header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private void rechazado(String cuerpo, String campo, String mensaje) throws Exception {
		long antes = movimientos.count();
		ingresar(cuerpo, admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("Revisa los datos ingresados."))
				.andExpect(jsonPath("$.campos." + campo).value(mensaje));
		assertThat(movimientos.count()).isEqualTo(antes);
	}

	@Test
	void guardaValorFechaConceptoYUsuarioYSumaSoloAlEfectivo() throws Exception {
		SaldosRespuesta antes = saldos.saldos();

		String json = ingresar(cuerpo("50000.50", FECHA, "  Base para cambio  "), admin)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.tipo").value("INGRESO"))
				.andExpect(jsonPath("$.medio").value("EFECTIVO"))
				.andExpect(jsonPath("$.valor").value(50000.5))
				.andExpect(jsonPath("$.fecha").value(FECHA))
				.andExpect(jsonPath("$.concepto").value("Base para cambio"))
				.andExpect(jsonPath("$.registradoPorId").value(admin.getId()))
				.andExpect(jsonPath("$.registradoPorNombre").value(admin.getNombre()))
				.andExpect(jsonPath("$.jornadaId").value(jornada.getId()))
				.andReturn().getResponse().getContentAsString();

		Number id = JsonPath.read(json, "$.id");
		MovimientoCaja guardado = movimientos.findById(id.longValue()).orElseThrow();
		assertThat(guardado.getTipo()).isEqualTo(TipoMovimientoCaja.INGRESO);
		assertThat(guardado.getMedio()).isEqualTo(MedioPago.EFECTIVO);
		assertThat(guardado.getValor()).isEqualByComparingTo("50000.50");
		assertThat(guardado.getFecha()).isEqualTo(Instant.parse(FECHA));
		assertThat(guardado.getConcepto()).isEqualTo("Base para cambio");
		assertThat(guardado.getRegistradoPor().getId()).isEqualTo(admin.getId());

		SaldosRespuesta despues = saldos.saldos();
		assertThat(despues.efectivo()).isEqualByComparingTo(antes.efectivo().add(new BigDecimal("50000.50")));
		assertThat(despues.transferencias()).isEqualByComparingTo(antes.transferencias());
		assertThat(auditoria.findByEntidadAndEntidadIdOrderByFechaAscIdAsc("MovimientoCaja", id.longValue()))
				.singleElement().satisfies(r -> {
					assertThat(r.getTipoOperacion()).isEqualTo("INGRESO_REGISTRADO");
					assertThat(r.getUsuario().getId()).isEqualTo(admin.getId());
				});
	}

	@Test
	void reenviarElMismoIngresoDevuelveElYaRegistradoSinSumarOtraVez() throws Exception {
		// Con nanosegundos: la base guarda microsegundos y el reintento debe coincidir igual.
		String solicitud = cuerpo("5000", "2026-01-15T15:00:00.123456789Z", "Base", UUID.randomUUID().toString());
		String primero = ingresar(solicitud, admin).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long total = movimientos.count();
		long auditados = auditoria.count();

		String segundo = ingresar(solicitud, admin).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		assertThat(JsonPath.<Number>read(segundo, "$.id")).isEqualTo(JsonPath.<Number>read(primero, "$.id"));
		assertThat(movimientos.count()).isEqualTo(total);
		assertThat(auditoria.count()).isEqualTo(auditados);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("15000");
	}

	@Test
	void elMismoIdentificadorConOtrosDatosSeRechaza() throws Exception {
		String operacion = UUID.randomUUID().toString();
		ingresar(cuerpo("5000", FECHA, "Base", operacion), admin).andExpect(status().isCreated());

		for (String otro : List.of(cuerpo("6000", FECHA, "Base", operacion), cuerpo("5000", FECHA, "Otro", operacion),
				cuerpo("5000", "2026-01-16T15:00:00Z", "Base", operacion))) {
			ingresar(otro, admin).andExpect(status().isConflict()).andExpect(jsonPath("$.mensaje")
					.value("Ese identificador de operación ya se usó en otro movimiento."));
		}
		ingresar(cuerpo("5000", FECHA, "Base", operacion), cuenta(Rol.ADMINISTRADOR)).andExpect(status().isConflict());
		assertThatThrownBy(() -> servicio.registrarRetiro(new BigDecimal("5000"), "Base", UUID.fromString(operacion),
				admin.getId())).isInstanceOf(OperacionRepetidaException.class);

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("15000");
	}

	@Test
	void sinJornadaAbiertaAbreUnaQueConservaElEfectivoAnterior() throws Exception {
		jornada.setEstado(EstadoJornada.CERRADA);
		jornadas.flush();

		ingresar(cuerpo("5000", FECHA, "Base"), admin).andExpect(status().isCreated());

		assertThat(saldos.saldos().jornadaId()).isNotEqualTo(jornada.getId());
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("15000.00");
	}

	@Test
	void losCamposVaciosSeRechazanIndicandoCadaUno() throws Exception {
		for (String vacio : List.of("{}", cuerpo("", "", "   ", ""))) {
			rechazado(vacio, "valor", "Ingresa el valor");
			rechazado(vacio, "fecha", "Ingresa la fecha");
			rechazado(vacio, "concepto", "Ingresa el concepto");
			rechazado(vacio, "identificadorOperacion", "Falta el identificador de la operación");
		}
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "0.00", "-1", "-50000" })
	void unValorMenorOIgualACeroSeRechaza(String valor) throws Exception {
		rechazado(cuerpo(valor, FECHA, "Base"), "valor", "El valor debe ser mayor que cero");
	}

	@Test
	void losDatosFueraDeLimiteSeRechazan() throws Exception {
		rechazado(cuerpo("10.001", FECHA, "Base"), "valor", "El valor admite hasta 12 enteros y 2 decimales");
		rechazado(cuerpo("1000000000000", FECHA, "Base"), "valor", "El valor admite hasta 12 enteros y 2 decimales");
		rechazado(cuerpo("10", FECHA, "x".repeat(256)), "concepto", "El concepto no puede superar 255 caracteres");
		rechazado(cuerpo("10", Instant.now().plus(1, ChronoUnit.DAYS).toString(), "Base"), "fecha",
				"La fecha no puede ser futura");
	}

	@Test
	void unFormatoIlegibleResponde400() throws Exception {
		for (String malo : List.of("{roto", cuerpo("abc", FECHA, "Base"), cuerpo("10", "ayer", "Base"),
				cuerpo("10", FECHA, "Base", "no-es-uuid"))) {
			ingresar(malo, admin).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.mensaje").value("La solicitud no tiene un formato válido."));
		}
	}

	@ParameterizedTest
	@EnumSource(value = Rol.class, names = "ADMINISTRADOR", mode = EnumSource.Mode.EXCLUDE)
	void losDemasRolesNoRegistranIngresos(Rol rol) throws Exception {
		Usuario otro = cuenta(rol);
		long antes = movimientos.count();

		ingresar(cuerpo("5000", FECHA, "Base"), otro).andExpect(status().isForbidden());
		assertThatThrownBy(() -> servicio.registrarIngreso(BigDecimal.TEN,
				Instant.parse(FECHA), "Base", UUID.randomUUID(), otro.getId())).isInstanceOf(AccessDeniedException.class);

		assertThat(movimientos.count()).isEqualTo(antes);
	}

	@Test
	void sinSesionResponde401() throws Exception {
		mvc.perform(post("/api/caja/ingresos").contentType(MediaType.APPLICATION_JSON)
				.content(cuerpo("5000", FECHA, "Base"))).andExpect(status().isUnauthorized());
	}

}
