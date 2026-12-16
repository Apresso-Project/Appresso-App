package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auth.JwtService;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Solicitudes de retiro solo por la API (6.3.2, SCRUM-170): el contrato de
 * docs/api-solicitudes-retiro.md, los permisos de cada rol en la ruta y en el servicio, y que los
 * saldos solo cambian al aprobar. Las reglas de cada operación se prueban en
 * {@link SolicitudRetiroTest}, {@link DecisionSolicitudRetiroTest} e {@link HistorialCajaTest}; la
 * concurrencia, en {@link SolicitudesRetiroConcurrenciaTest}.
 */
@SpringBootTest
@Transactional
class SolicitudesRetiroContratoTest {

	private static final String[] CAMPOS_SOLICITUD = { "id", "valor", "motivo", "estado", "fechaSolicitud", "cajeroId",
			"cajeroNombre", "resueltaPorId", "resueltaPorNombre", "fechaResolucion", "identificadorOperacion" };

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired JornadaRepository jornadas;
	@Autowired SolicitudRetiroService servicio;
	@Autowired SolicitudRetiroRepository solicitudes;
	@Autowired SaldoCajaService saldos;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	Jornada jornada;
	BigDecimal transferenciasIniciales;

	@BeforeEach
	void cajaConDiezMil() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		cajero = cuenta(Rol.CAJERO);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);
		transferenciasIniciales = saldos.saldos().transferencias();
	}

	// ------------------------------------------------------------------ utilidades

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		return usuarios.save(u);
	}

	private MockHttpServletResponse enviar(HttpMethod metodo, String ruta, String cuerpo, Usuario quien)
			throws Exception {
		return mvc.perform(request(metodo, ruta).header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo)).andReturn().getResponse();
	}

	private MockHttpServletResponse solicitar(String valor, Usuario quien) throws Exception {
		return enviar(HttpMethod.POST, "/api/solicitudes-retiro", """
				{"valor":"%s","motivo":"Hielo","identificadorOperacion":"%s"}""".formatted(valor, UUID.randomUUID()),
				quien);
	}

	private MockHttpServletResponse decidir(Number id, String decision, Usuario quien) throws Exception {
		return enviar(HttpMethod.PATCH, "/api/solicitudes-retiro/" + id + "/decision",
				"{\"decision\":\"" + decision + "\"}", quien);
	}

	private Number idDe(MockHttpServletResponse respuesta) throws Exception {
		return JsonPath.read(respuesta.getContentAsString(), "$.id");
	}

	private void assertSaldos(String efectivo) {
		assertThat(saldos.saldos().efectivo()).as("efectivo").isEqualByComparingTo(efectivo);
		assertThat(saldos.saldos().transferencias()).as("transferencias").isEqualByComparingTo(transferenciasIniciales);
	}

	@Test
	void elListadoConservaUnaPendienteAnteriorAMasDeCienResueltas() throws Exception {
		Instant fecha = Instant.parse("2026-11-01T00:00:00Z");
		SolicitudRetiro antigua = nuevaParaListado(fecha);
		solicitudes.save(antigua);
		solicitudes.saveAll(IntStream.rangeClosed(1, 101).mapToObj(i -> {
			SolicitudRetiro resuelta = nuevaParaListado(fecha.plusSeconds(i));
			resuelta.setEstado(EstadoSolicitudRetiro.RECHAZADA);
			resuelta.setFechaResolucion(resuelta.getFechaSolicitud());
			resuelta.setResueltaPor(admin);
			return resuelta;
		}).toList());

		for (Usuario lector : List.of(admin, cajero)) {
			var respuesta = enviar(HttpMethod.GET, "/api/solicitudes-retiro", "", lector);
			assertThat(respuesta.getStatus()).isEqualTo(200);
			var listado = JsonPath.parse(respuesta.getContentAsString());
			assertThat(listado.<List<Number>>read("$[?(@.estado == 'PENDIENTE')].id"))
					.anyMatch(id -> id.longValue() == antigua.getId());
			assertThat(listado.<List<?>>read("$[?(@.estado != 'PENDIENTE')]")).hasSize(100);
		}
	}

	private SolicitudRetiro nuevaParaListado(Instant fecha) {
		SolicitudRetiro solicitud = new SolicitudRetiro();
		solicitud.setCajero(cajero);
		solicitud.setValor(BigDecimal.TEN);
		solicitud.setMotivo("Compra de hielo");
		solicitud.setEstado(EstadoSolicitudRetiro.PENDIENTE);
		solicitud.setFechaSolicitud(fecha);
		solicitud.setIdentificadorOperacion(UUID.randomUUID());
		return solicitud;
	}

	// ------------------------------------------------------------------ saldos

	@Test
	void elEfectivoSoloCambiaAlAprobarYLasTransferenciasNunca() throws Exception {
		Number aprobar = idDe(solicitar("3000", cajero));
		Number rechazar = idDe(solicitar("2000", cajero));
		assertSaldos("10000");

		decidir(rechazar, "RECHAZADA", admin);
		assertSaldos("10000");

		decidir(aprobar, "APROBADA", admin);
		assertSaldos("7000");

		// Repetir cualquiera de las dos decisiones no mueve nada.
		assertThat(decidir(aprobar, "APROBADA", admin).getStatus()).isEqualTo(409);
		assertThat(decidir(rechazar, "APROBADA", admin).getStatus()).isEqualTo(409);
		assertSaldos("7000");
	}

	@Test
	void elSaldoEsElInicialMasLoQueMuestraElHistorial() throws Exception {
		enviar(HttpMethod.POST, "/api/caja/ingresos", """
				{"valor":"500","fecha":"2026-01-15T15:00:00Z","concepto":"Base","identificadorOperacion":"%s"}"""
				.formatted(UUID.randomUUID()), admin);
		decidir(idDe(solicitar("1200.50", cajero)), "APROBADA", admin);
		solicitar("999", cajero); // pendiente: no está en el historial

		String json = enviar(HttpMethod.GET, "/api/caja/movimientos?jornadaId=" + jornada.getId(), "", admin)
				.getContentAsString();
		List<Map<String, Object>> movimientos = JsonPath.read(json, "$.movimientos");
		BigDecimal neto = movimientos.stream()
				.map(m -> new BigDecimal(m.get("valor").toString()).multiply(
						"RETIRO".equals(m.get("tipo")) ? BigDecimal.ONE.negate() : BigDecimal.ONE))
				.reduce(BigDecimal.ZERO, BigDecimal::add);

		assertThat(movimientos).hasSize(2);
		assertThat(new BigDecimal("10000").add(neto)).isEqualByComparingTo(saldos.saldos().efectivo());
		assertSaldos("9299.50");
	}

	// ------------------------------------------------------------------ permisos

	@ParameterizedTest
	@EnumSource(value = Rol.class, names = { "MESERO", "COCINERO", "CLIENTE" })
	void losRolesSinCajaNoSolicitanNiConsultanEnLaRutaNiEnElServicio(Rol rol) throws Exception {
		Usuario otro = cuenta(rol);

		assertThat(solicitar("1000", otro).getStatus()).isEqualTo(403);
		assertThat(enviar(HttpMethod.GET, "/api/solicitudes-retiro", "", otro).getStatus()).isEqualTo(403);
		assertThat(enviar(HttpMethod.GET, "/api/caja/movimientos", "", otro).getStatus()).isEqualTo(403);
		assertThatThrownBy(() -> servicio.solicitar(BigDecimal.TEN, "Hielo", UUID.randomUUID(), otro.getId()))
				.isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> servicio.listar(null, otro.getId())).isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void elCajeroSolicitaYConsultaPeroNoDecideNiVeLasDeOtros() throws Exception {
		Number propia = idDe(solicitar("1000", cajero));
		Number ajena = idDe(solicitar("1000", cuenta(Rol.CAJERO)));

		assertThat(decidir(propia, "APROBADA", cajero).getStatus()).isEqualTo(403);
		String lista = enviar(HttpMethod.GET, "/api/solicitudes-retiro", "", cajero).getContentAsString();
		List<Number> ids = JsonPath.read(lista, "$[*].id");
		assertThat(ids).extracting(Number::longValue).contains(propia.longValue()).doesNotContain(ajena.longValue());
		assertSaldos("10000");
	}

	@Test
	void sinSesionTodoResponde401() throws Exception {
		for (var peticion : List.of(request(HttpMethod.POST, "/api/solicitudes-retiro"),
				request(HttpMethod.GET, "/api/solicitudes-retiro"),
				request(HttpMethod.PATCH, "/api/solicitudes-retiro/1/decision"),
				request(HttpMethod.GET, "/api/caja/movimientos"))) {
			assertThat(mvc.perform(peticion.contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn()
					.getResponse().getStatus()).isEqualTo(401);
		}
	}

	// ------------------------------------------------------------------ contrato

	@Test
	void lasRespuestasTienenExactamenteLosCamposDelContrato() throws Exception {
		MockHttpServletResponse creada = solicitar("1000", cajero);
		assertThat(creada.getStatus()).isEqualTo(201);
		assertThat(JsonPath.<Map<String, Object>>read(creada.getContentAsString(), "$")).containsOnlyKeys(CAMPOS_SOLICITUD);

		String lista = enviar(HttpMethod.GET, "/api/solicitudes-retiro", "", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(lista, "$[0]")).containsOnlyKeys(CAMPOS_SOLICITUD);

		String decidida = decidir(idDe(creada), "APROBADA", admin).getContentAsString();
		Map<String, Object> campos = JsonPath.read(decidida, "$");
		assertThat(campos).containsOnlyKeys(CAMPOS_SOLICITUD);
		assertThat(campos.get("valor")).isInstanceOf(Number.class);
		assertThat(campos).containsEntry("estado", "APROBADA");
	}

	@Test
	void losErroresTienenElFormatoDelContrato() throws Exception {
		String vacia = enviar(HttpMethod.POST, "/api/solicitudes-retiro", "{}", cajero).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(vacia, "$")).containsOnlyKeys("mensaje", "campos");
		assertThat(JsonPath.<Map<String, Object>>read(vacia, "$.campos").keySet())
				.isEqualTo(Set.of("valor", "motivo", "identificadorOperacion"));

		Number id = idDe(solicitar("1000", cajero));
		String sinDecision = enviar(HttpMethod.PATCH, "/api/solicitudes-retiro/" + id + "/decision", "{}", admin)
				.getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(sinDecision, "$.campos")).containsOnlyKeys("decision");

		decidir(id, "RECHAZADA", admin);
		String resuelta = decidir(id, "APROBADA", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(resuelta, "$")).containsOnlyKeys("mensaje");

		String sinSaldo = decidir(idDe(solicitar("20000", cajero)), "APROBADA", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(sinSaldo, "$")).containsOnlyKeys("mensaje", "campos");

		String prohibido = decidir(id, "APROBADA", cajero).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(prohibido, "$")).containsOnlyKeys("mensaje");
	}

}
