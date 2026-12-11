package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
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

/** Retiros directos de efectivo (6.3.1, RF-33) con la cadena de seguridad real. La caja parte de 10000. */
@SpringBootTest
@Transactional
class RetiroDirectoTest {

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

	private static String cuerpo(String valor, String concepto) {
		return cuerpo(valor, concepto, UUID.randomUUID().toString());
	}

	private static String cuerpo(String valor, String concepto, String operacion) {
		return "{\"valor\":\"%s\",\"concepto\":\"%s\",\"identificadorOperacion\":\"%s\"}"
				.formatted(valor, concepto, operacion);
	}

	private ResultActions retirar(String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(post("/api/caja/retiros").header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private void rechazado(String cuerpo, String campo, String mensaje) throws Exception {
		long antes = movimientos.count();
		retirar(cuerpo, admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("Revisa los datos ingresados."))
				.andExpect(jsonPath("$.campos." + campo).value(mensaje));
		assertThat(movimientos.count()).isEqualTo(antes);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
	}

	@Test
	void descuentaSoloDelEfectivoYQuedaEnElLibroYEnAuditoria() throws Exception {
		BigDecimal transferencias = saldos.saldos().transferencias();
		Instant antes = Instant.now().minusSeconds(5);

		String json = retirar(cuerpo("4000.50", "  Proveedor  "), admin)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.tipo").value("RETIRO"))
				.andExpect(jsonPath("$.medio").value("EFECTIVO"))
				.andExpect(jsonPath("$.valor").value(4000.5))
				.andExpect(jsonPath("$.concepto").value("Proveedor"))
				.andExpect(jsonPath("$.registradoPorId").value(admin.getId()))
				.andExpect(jsonPath("$.jornadaId").value(jornada.getId()))
				.andReturn().getResponse().getContentAsString();

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("5999.50");
		assertThat(saldos.saldos().transferencias()).isEqualByComparingTo(transferencias);

		Number id = JsonPath.read(json, "$.id");
		MovimientoCaja guardado = movimientos.findById(id.longValue()).orElseThrow();
		assertThat(guardado.getTipo()).isEqualTo(TipoMovimientoCaja.RETIRO);
		assertThat(guardado.getValor()).isEqualByComparingTo("4000.50");
		assertThat(guardado.getFecha()).isBetween(antes, Instant.now().plusSeconds(5));
		assertThat(guardado.getRegistradoPor().getId()).isEqualTo(admin.getId());
		assertThat(guardado.getAutorizadoPor().getId()).isEqualTo(admin.getId());
		assertThat(guardado.getSolicitudRetiro()).isNull();
		assertThat(auditoria.findByEntidadAndEntidadIdOrderByFechaAscIdAsc("MovimientoCaja", id.longValue()))
				.singleElement().satisfies(r -> {
					assertThat(r.getTipoOperacion()).isEqualTo("RETIRO_REGISTRADO");
					assertThat(r.getUsuario().getId()).isEqualTo(admin.getId());
				});
	}

	@Test
	void sePuedeRetirarTodoElSaldoPeroNoMas() throws Exception {
		long antes = movimientos.count();
		retirar(cuerpo("10000.01", "Demasiado"), admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("El retiro supera el efectivo disponible en caja."))
				.andExpect(jsonPath("$.campos.valor").exists());
		assertThat(movimientos.count()).isEqualTo(antes);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");

		retirar(cuerpo("10000", "Todo"), admin).andExpect(status().isCreated());
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("0");
		retirar(cuerpo("0.01", "Otro"), admin).andExpect(status().isConflict());
	}

	@Test
	void reenviarElMismoRetiroNoDescuentaOtraVezAunqueYaNoAlcanceElSaldo() throws Exception {
		String solicitud = cuerpo("8000", "Proveedor", UUID.randomUUID().toString());
		String primero = retirar(solicitud, admin).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		long total = movimientos.count();

		String segundo = retirar(solicitud, admin).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		assertThat(JsonPath.<Number>read(segundo, "$.id")).isEqualTo(JsonPath.<Number>read(primero, "$.id"));
		assertThat(movimientos.count()).isEqualTo(total);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("2000");
	}

	@Test
	void elMismoIdentificadorConOtroValorSeRechaza() throws Exception {
		String operacion = UUID.randomUUID().toString();
		retirar(cuerpo("1000", "Proveedor", operacion), admin).andExpect(status().isCreated());

		retirar(cuerpo("2000", "Proveedor", operacion), admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Ese identificador de operación ya se usó en otro movimiento."));

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("9000");
	}

	@Test
	void sinJornadaAbiertaDescuentaDelEfectivoQueHabia() throws Exception {
		jornada.setEstado(EstadoJornada.CERRADA);
		jornadas.flush();

		retirar(cuerpo("3000", "Proveedor"), admin).andExpect(status().isCreated());

		assertThat(saldos.saldos().jornadaId()).isNotEqualTo(jornada.getId());
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("7000");
	}

	@Test
	void losCamposVaciosOFueraDeLimiteSeRechazan() throws Exception {
		for (String vacio : List.of("{}", cuerpo("", "   ", ""))) {
			rechazado(vacio, "valor", "Ingresa el valor");
			rechazado(vacio, "concepto", "Ingresa el concepto");
			rechazado(vacio, "identificadorOperacion", "Falta el identificador de la operación");
		}
		rechazado(cuerpo("10.001", "Base"), "valor", "El valor admite hasta 12 enteros y 2 decimales");
		rechazado(cuerpo("10", "x".repeat(256)), "concepto", "El concepto no puede superar 255 caracteres");
	}

	@ParameterizedTest
	@ValueSource(strings = { "0", "-1" })
	void unValorMenorOIgualACeroSeRechaza(String valor) throws Exception {
		rechazado(cuerpo(valor, "Proveedor"), "valor", "El valor debe ser mayor que cero");
	}

	@ParameterizedTest
	@EnumSource(value = Rol.class, names = "ADMINISTRADOR", mode = EnumSource.Mode.EXCLUDE)
	void losDemasRolesNoRetiran(Rol rol) throws Exception {
		Usuario otro = cuenta(rol);
		long antes = movimientos.count();

		retirar(cuerpo("1000", "Proveedor"), otro).andExpect(status().isForbidden());
		assertThatThrownBy(() -> servicio.registrarRetiro(BigDecimal.TEN, "Proveedor", UUID.randomUUID(),
				otro.getId()))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(movimientos.count()).isEqualTo(antes);
	}

	@Test
	void sinSesionResponde401() throws Exception {
		mvc.perform(post("/api/caja/retiros").contentType(MediaType.APPLICATION_JSON)
				.content(cuerpo("1000", "Proveedor"))).andExpect(status().isUnauthorized());
	}

}
