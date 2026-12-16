package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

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

/**
 * Historial de caja con trazabilidad (6.3.2, RF-37, SCRUM-165). En la jornada de la prueba hay, del más
 * antiguo al más reciente: un ingreso, un pago en efectivo, un retiro solicitado por el cajero y
 * aprobado por el administrador, y un retiro directo.
 */
@SpringBootTest
@Transactional
class HistorialCajaTest {

	@MockitoBean PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired JornadaRepository jornadas;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	Jornada jornada;
	Long comandaId;
	Long solicitudId;

	@BeforeEach
	void prepararMovimientos() throws Exception {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR, "Laura Administradora");
		cajero = cuenta(Rol.CAJERO, "Carlos Cajero");
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);

		String haceUnMinuto = Instant.now().minus(1, ChronoUnit.MINUTES).toString();
		enviar(HttpMethod.POST, "/api/caja/ingresos", """
				{"valor":"5000","fecha":"%s","concepto":"Base","identificadorOperacion":"%s"}"""
				.formatted(haceUnMinuto, UUID.randomUUID()), admin).andExpect(status().isCreated());

		comandaId = comandaLista("2000");
		enviar(HttpMethod.POST, "/api/pagos/efectivo", """
				{"comandaId":%d,"identificadorOperacion":"%s"}""".formatted(comandaId, UUID.randomUUID()), cajero)
				.andExpect(status().isCreated());

		String solicitud = enviar(HttpMethod.POST, "/api/solicitudes-retiro", """
				{"valor":"1000","motivo":"Compra de hielo","identificadorOperacion":"%s"}"""
				.formatted(UUID.randomUUID()), cajero).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		solicitudId = JsonPath.<Number>read(solicitud, "$.id").longValue();
		enviar(HttpMethod.PATCH, "/api/solicitudes-retiro/" + solicitudId + "/decision", "{\"decision\":\"APROBADA\"}",
				admin).andExpect(status().isOk());

		enviar(HttpMethod.POST, "/api/caja/retiros", """
				{"valor":"500","concepto":"Proveedor","identificadorOperacion":"%s"}""".formatted(UUID.randomUUID()),
				admin).andExpect(status().isCreated());
	}

	private Usuario cuenta(Rol rol, String nombre) {
		Usuario u = new Usuario();
		u.setNombre(nombre);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		return usuarios.save(u);
	}

	private Long comandaLista(String total) {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		Comanda c = new Comanda();
		c.setMesa(mesas.save(mesa));
		c.setMesero(admin);
		c.setEstado(EstadoComanda.LISTA);
		c.setSubtotal(new BigDecimal(total));
		c.setTotal(new BigDecimal(total));
		return comandas.save(c).getId();
	}

	private ResultActions enviar(HttpMethod metodo, String ruta, String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(request(metodo, ruta).header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private ResultActions historial(String consulta, Usuario quien) throws Exception {
		return mvc.perform(get("/api/caja/movimientos" + consulta).header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	@Test
	void muestraCadaMovimientoConValorConceptoFechaYQuienLoRegistroYAutorizo() throws Exception {
		historial("?jornadaId=" + jornada.getId(), admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(4))
				.andExpect(jsonPath("$.hayMas").value(false))
				.andExpect(jsonPath("$.movimientos[*].tipo").value(org.hamcrest.Matchers.contains(
						"RETIRO", "RETIRO", "PAGO", "INGRESO")))
				// Retiro directo: lo registra y lo autoriza el administrador.
				.andExpect(jsonPath("$.movimientos[0].concepto").value("Proveedor"))
				.andExpect(jsonPath("$.movimientos[0].registradoPorNombre").value("Laura Administradora"))
				.andExpect(jsonPath("$.movimientos[0].autorizadoPorNombre").value("Laura Administradora"))
				.andExpect(jsonPath("$.movimientos[0].solicitudRetiroId").doesNotExist())
				// Retiro aprobado: lo solicita el cajero y lo autoriza el administrador.
				.andExpect(jsonPath("$.movimientos[1].valor").value(1000))
				.andExpect(jsonPath("$.movimientos[1].concepto").value("Compra de hielo"))
				.andExpect(jsonPath("$.movimientos[1].registradoPorId").value(cajero.getId()))
				.andExpect(jsonPath("$.movimientos[1].registradoPorNombre").value("Carlos Cajero"))
				.andExpect(jsonPath("$.movimientos[1].autorizadoPorId").value(admin.getId()))
				.andExpect(jsonPath("$.movimientos[1].autorizadoPorNombre").value("Laura Administradora"))
				.andExpect(jsonPath("$.movimientos[1].solicitudRetiroId").value(solicitudId))
				// Pago: lo registra quien lo confirmó; no hay autorización.
				.andExpect(jsonPath("$.movimientos[2].medio").value("EFECTIVO"))
				.andExpect(jsonPath("$.movimientos[2].comandaId").value(comandaId))
				.andExpect(jsonPath("$.movimientos[2].registradoPorNombre").value("Carlos Cajero"))
				.andExpect(jsonPath("$.movimientos[2].autorizadoPorId").doesNotExist())
				// Ingreso.
				.andExpect(jsonPath("$.movimientos[3].concepto").value("Base"))
				.andExpect(jsonPath("$.movimientos[3].autorizadoPorId").doesNotExist())
				.andExpect(jsonPath("$.movimientos[3].fecha").exists());
	}

	@Test
	void cadaMovimientoTieneExactamenteLosCamposDelContrato() throws Exception {
		String json = historial("?jornadaId=" + jornada.getId(), admin).andReturn().getResponse().getContentAsString();
		assertThat(JsonPath.<Map<String, Object>>read(json, "$"))
				.containsOnlyKeys("movimientos", "pagina", "tamano", "total", "hayMas");
		assertThat(JsonPath.<Map<String, Object>>read(json, "$.movimientos[0]")).containsOnlyKeys("id", "tipo", "medio",
				"valor", "concepto", "fecha", "jornadaId", "registradoPorId", "registradoPorNombre", "autorizadoPorId",
				"autorizadoPorNombre", "comandaId", "solicitudRetiroId");
	}

	@Test
	void sePuedeFiltrarPorTipoYPaginar() throws Exception {
		historial("?jornadaId=" + jornada.getId() + "&tipo=RETIRO", admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(2))
				.andExpect(jsonPath("$.movimientos[*].tipo").value(org.hamcrest.Matchers.everyItem(
						org.hamcrest.Matchers.is("RETIRO"))));

		historial("?jornadaId=" + jornada.getId() + "&tamano=3", admin)
				.andExpect(jsonPath("$.movimientos.length()").value(3))
				.andExpect(jsonPath("$.hayMas").value(true));
		historial("?jornadaId=" + jornada.getId() + "&tamano=3&pagina=1", admin)
				.andExpect(jsonPath("$.movimientos.length()").value(1))
				.andExpect(jsonPath("$.movimientos[0].tipo").value("INGRESO"))
				.andExpect(jsonPath("$.hayMas").value(false));
	}

	@Test
	void elCajeroVeSoloLaJornadaActualAunquePidaOtra() throws Exception {
		Jornada anterior = new Jornada();
		anterior.setSaldoInicialEfectivo(BigDecimal.ZERO);
		anterior.setAbiertaPor(admin);
		anterior.setEstado(EstadoJornada.CERRADA);
		jornadas.saveAndFlush(anterior);

		String json = historial("?jornadaId=" + anterior.getId(), cajero).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		List<Number> deJornadas = JsonPath.read(json, "$.movimientos[*].jornadaId");
		assertThat(deJornadas).isNotEmpty().allSatisfy(id -> assertThat(id.longValue()).isEqualTo(jornada.getId()));
	}

	@Test
	void losParametrosFueraDeRangoSeRechazan() throws Exception {
		historial("?tamano=0", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.tamano").value("El tamaño debe estar entre 1 y 200"));
		historial("?tamano=201", admin).andExpect(status().isBadRequest());
		historial("?pagina=-1", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.pagina").value("La página no puede ser negativa"));
		historial("?tipo=OTRO", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("La solicitud no tiene un formato válido."));
	}

	@Test
	void losDemasRolesNoVenElHistorial() throws Exception {
		for (Rol rol : List.of(Rol.MESERO, Rol.COCINERO, Rol.CLIENTE)) {
			historial("", cuenta(rol, "Otro " + rol)).andExpect(status().isForbidden());
		}
		mvc.perform(get("/api/caja/movimientos")).andExpect(status().isUnauthorized());
	}

}
