package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.auth.JwtService;
import com.appresso.backend.comandas.Comanda;
import com.appresso.backend.comandas.ComandaRepository;
import com.appresso.backend.comandas.EstadoComanda;
import com.appresso.backend.comandas.EstadoMesa;
import com.appresso.backend.comandas.Mesa;
import com.appresso.backend.comandas.MesaRepository;
import com.appresso.backend.tiemporeal.PublicadorTiempoReal;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/**
 * Pagos, ingresos y retiros juntos, solo por la API (6.3.1): el contrato de docs/api-pagos.md y que
 * efectivo y transferencias no se cruzan (RF-31). Las reglas de cada operación se prueban en
 * {@link PagoControllerTest}, {@link IngresoEfectivoTest} y {@link RetiroDirectoTest}.
 */
@SpringBootTest
@Transactional
class CajaContratoTest {

	private static final String FECHA = "2026-01-15T15:00:00Z";

	@MockitoBean PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired JwtService jwt;
	@Autowired EntityManager em;

	MockMvc mvc;
	Usuario admin;
	Jornada jornada;
	/** Otras pruebas pueden dejar transferencias en la base: se compara contra lo que había. */
	BigDecimal transferenciasIniciales;

	@BeforeEach
	void cajaConDiezMil() throws Exception {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);
		transferenciasIniciales = saldo("transferencias");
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

	private MockHttpServletResponse ingresar(String valor, Usuario quien) throws Exception {
		return enviar(HttpMethod.POST, "/api/caja/ingresos", """
				{"valor":"%s","fecha":"%s","concepto":"Base","identificadorOperacion":"%s"}"""
				.formatted(valor, FECHA, UUID.randomUUID()), quien);
	}

	private MockHttpServletResponse retirar(String valor, Usuario quien) throws Exception {
		return enviar(HttpMethod.POST, "/api/caja/retiros", """
				{"valor":"%s","concepto":"Proveedor","identificadorOperacion":"%s"}"""
				.formatted(valor, UUID.randomUUID()), quien);
	}

	private MockHttpServletResponse pagar(String medio, String total) throws Exception {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		Comanda c = new Comanda();
		c.setMesa(mesas.save(mesa));
		c.setMesero(admin);
		c.setEstado(EstadoComanda.LISTA);
		c.setSubtotal(new BigDecimal(total));
		c.setTotal(new BigDecimal(total));
		return enviar(HttpMethod.POST, "/api/pagos/" + medio, "{\"comandaId\":" + comandas.save(c).getId() + "}", admin);
	}

	private BigDecimal saldo(String campo) throws Exception {
		String json = mvc.perform(get("/api/caja/saldos").header("Authorization", "Bearer " + jwt.generar(admin)))
				.andReturn().getResponse().getContentAsString();
		return new BigDecimal(JsonPath.<Number>read(json, "$." + campo).toString());
	}

	/** {@code transferencias} es lo que entró por transferencia durante la prueba. */
	private void assertSaldos(String efectivo, String transferencias) throws Exception {
		assertThat(saldo("efectivo")).as("efectivo").isEqualByComparingTo(efectivo);
		assertThat(saldo("transferencias").subtract(transferenciasIniciales)).as("transferencias")
				.isEqualByComparingTo(transferencias);
	}

	/** Lo que quedó guardado en la base para esta jornada, no lo que Hibernate tiene en memoria. */
	private List<MovimientoCaja> libro() {
		em.flush();
		em.clear();
		return movimientos.findAll().stream().filter(m -> m.getJornada().getId().equals(jornada.getId())).toList();
	}

	// ------------------------------------------------------------------ separación de saldos y registro

	@Test
	void cadaOperacionMueveSoloSuSaldoYQuedaEnElLibroConImportePositivo() throws Exception {
		assertSaldos("10000", "0");
		assertThat(pagar("efectivo", "12500").getStatus()).isEqualTo(201);
		assertSaldos("22500", "0");
		assertThat(pagar("transferencia", "40000").getStatus()).isEqualTo(201);
		assertSaldos("22500", "40000");
		assertThat(ingresar("5000.50", admin).getStatus()).isEqualTo(201);
		assertSaldos("27500.50", "40000");
		assertThat(retirar("7500.25", admin).getStatus()).isEqualTo(201);
		assertSaldos("20000.25", "40000");

		assertThat(libro()).extracting(m -> m.getTipo() + " " + m.getMedio() + " " + m.getValor().toPlainString())
				.containsExactlyInAnyOrder("PAGO EFECTIVO 12500.00", "PAGO TRANSFERENCIA 40000.00",
						"INGRESO EFECTIVO 5000.50", "RETIRO EFECTIVO 7500.25");
		assertThat(libro()).allSatisfy(m -> {
			assertThat(m.getValor()).isPositive();
			assertThat(m.getRegistradoPor().getId()).isEqualTo(admin.getId());
			assertThat(m.getFecha()).isNotNull();
			assertThat(m.getConcepto()).isNotBlank();
		});
	}

	@Test
	void unRetiroNoPuedeUsarElDineroDeLasTransferencias() throws Exception {
		pagar("transferencia", "100000");

		assertThat(retirar("10001", admin).getStatus()).isEqualTo(409);

		assertSaldos("10000", "100000");
		assertThat(libro()).hasSize(1);
	}

	@Test
	void elClienteNoPuedeElegirMedioTipoUsuarioNiFechaDelRetiro() throws Exception {
		Usuario otro = cuenta(Rol.CAJERO);
		Instant antes = Instant.now().minusSeconds(5);
		for (String ruta : List.of("/api/caja/ingresos", "/api/caja/retiros")) {
			assertThat(enviar(HttpMethod.POST, ruta, """
					{"valor":"1000","fecha":"%s","concepto":"Base","identificadorOperacion":"%s","medio":"TRANSFERENCIA",
					 "tipo":"PAGO","registradoPorId":%d,"jornadaId":999}"""
					.formatted(FECHA, UUID.randomUUID(), otro.getId()), admin).getStatus()).isEqualTo(201);
		}

		assertSaldos("10000", "0");
		assertThat(libro()).extracting(MovimientoCaja::getTipo)
				.containsExactlyInAnyOrder(TipoMovimientoCaja.INGRESO, TipoMovimientoCaja.RETIRO);
		assertThat(libro()).allSatisfy(m -> {
			assertThat(m.getMedio()).isEqualTo(MedioPago.EFECTIVO);
			assertThat(m.getRegistradoPor().getId()).isEqualTo(admin.getId());
		});
		assertThat(libro()).filteredOn(m -> m.getTipo() == TipoMovimientoCaja.RETIRO).singleElement()
				.satisfies(m -> assertThat(m.getFecha()).isAfter(antes));
	}

	@Test
	void loQueSeRechazaNoDejaMovimientoNiAuditoriaNiCambiaSaldos() throws Exception {
		long auditados = auditoria.count();

		for (String valor : List.of("0", "-1", "-0.01", "0.001")) {
			assertThat(ingresar(valor, admin).getStatus()).as("ingreso " + valor).isEqualTo(400);
			assertThat(retirar(valor, admin).getStatus()).as("retiro " + valor).isEqualTo(400);
		}
		for (Rol rol : List.of(Rol.CAJERO, Rol.MESERO, Rol.COCINERO, Rol.CLIENTE)) {
			Usuario sinPermiso = cuenta(rol);
			assertThat(ingresar("1000", sinPermiso).getStatus()).as("ingreso " + rol).isEqualTo(403);
			assertThat(retirar("1000", sinPermiso).getStatus()).as("retiro " + rol).isEqualTo(403);
		}
		assertThat(retirar("10000.01", admin).getStatus()).isEqualTo(409);

		assertThat(libro()).isEmpty();
		assertThat(auditoria.count()).isEqualTo(auditados);
		assertSaldos("10000", "0");
	}

	@Test
	void unMovimientoRegistradoNoSePuedeEditarNiBorrar() throws Exception {
		Number id = JsonPath.read(ingresar("1000", admin).getContentAsString(), "$.id");

		for (String ruta : List.of("/api/caja/ingresos/", "/api/caja/retiros/", "/api/caja/movimientos/")) {
			for (HttpMethod metodo : List.of(HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE)) {
				assertThat(enviar(metodo, ruta + id, "{\"valor\":\"9\"}", admin).getStatus()).as(metodo + " " + ruta)
						.isEqualTo(403);
			}
		}
		assertSaldos("11000", "0");
	}

	// ------------------------------------------------------------------ contrato

	@Test
	void lasRespuestasTienenExactamenteLosCamposDelContrato() throws Exception {
		String[] campos = { "id", "tipo", "medio", "valor", "fecha", "concepto", "registradoPorId",
				"registradoPorNombre", "jornadaId", "identificadorOperacion" };
		String ingreso = ingresar("5000.50", admin).getContentAsString();
		String retiro = retirar("1000", admin).getContentAsString();

		assertThat(JsonPath.<Map<String, Object>>read(ingreso, "$")).containsOnlyKeys(campos);
		assertThat(JsonPath.<Map<String, Object>>read(retiro, "$")).containsOnlyKeys(campos);
		assertThat(JsonPath.<Object>read(ingreso, "$.valor")).isInstanceOf(Number.class);
		assertThat(JsonPath.<String>read(ingreso, "$.fecha")).isEqualTo(FECHA);
		assertThat(JsonPath.<String>read(retiro, "$.tipo")).isEqualTo("RETIRO");
		assertThat(JsonPath.<Number>read(retiro, "$.valor").intValue()).isEqualTo(1000);

		String saldos = enviar(HttpMethod.GET, "/api/caja/saldos", "", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(saldos, "$"))
				.containsOnlyKeys("efectivo", "transferencias", "jornadaId", "calculadoEn");
	}

	@Test
	void losErroresTienenElFormatoDelContrato() throws Exception {
		String vacio = enviar(HttpMethod.POST, "/api/caja/ingresos", "{}", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(vacio, "$")).containsOnlyKeys("mensaje", "campos");
		assertThat(JsonPath.<Map<String, Object>>read(vacio, "$.campos"))
				.containsOnlyKeys("valor", "fecha", "concepto", "identificadorOperacion");

		String sinFecha = enviar(HttpMethod.POST, "/api/caja/retiros", "{}", admin).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(sinFecha, "$.campos"))
				.containsOnlyKeys("valor", "concepto", "identificadorOperacion");

		String prohibido = retirar("1000", cuenta(Rol.CAJERO)).getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(prohibido, "$")).containsOnlyKeys("mensaje");
	}

}
