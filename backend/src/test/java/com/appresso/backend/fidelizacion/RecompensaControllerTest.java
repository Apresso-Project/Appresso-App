package com.appresso.backend.fidelizacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.auth.JwtService;
import com.appresso.backend.inventario.Categoria;
import com.appresso.backend.inventario.CategoriaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * SCRUM-158 y SCRUM-162 (HU 7.2.1, RF-54, RF-60): el administrador crea niveles con recompensa,
 * umbral y costo; los umbrales repetidos y los datos inválidos se rechazan; el nivel se aplica en
 * cuanto se guarda; y solo el administrador puede escribir.
 */
@SpringBootTest
@Transactional
class RecompensaControllerTest {

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired ClienteRepository clientes;
	@Autowired RecompensaRepository recompensas;
	@Autowired CategoriaRepository categorias;
	@Autowired ProductoRepository productos;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario mesero;
	Usuario clienteCuenta;
	/** Umbral base distinto en cada prueba: la base de pruebas puede traer niveles de otras clases. */
	int base;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		mesero = cuenta(Rol.MESERO);
		clienteCuenta = cuenta(Rol.CLIENTE);
		base = 50_000 + (int) (Math.random() * 40_000);
	}

	// ------------------------------------------------------------------ utilidades

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(rol.name().toLowerCase() + "." + UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash(codificador.encode("Clave-Segura-1"));
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private Producto producto(boolean activo) {
		Categoria categoria = new Categoria();
		categoria.setNombre("Cat " + UUID.randomUUID().toString().substring(0, 8));
		categorias.save(categoria);
		Producto p = new Producto();
		p.setCategoria(categoria);
		p.setNombre("Galleta " + UUID.randomUUID().toString().substring(0, 8));
		p.setPrecio(new BigDecimal("3000"));
		p.setStockActual(10);
		p.setActivo(activo);
		return productos.save(p);
	}

	private static String nivel(String nombre, String tipo, String valor, int umbral, int costo) {
		return """
				{"nombre":"%s","descripcion":"Para clientes frecuentes","tipo":"%s","valor":%s,
				 "puntosMinimos":%d,"costoPuntos":%d}""".formatted(nombre, tipo, valor, umbral, costo);
	}

	private String descuento(int umbral, int costo) {
		return nivel("10 % de descuento", "DESCUENTO_PORCENTAJE", "10", umbral, costo);
	}

	private ResultActions enviar(MockHttpServletRequestBuilder peticion, Usuario quien, String cuerpo) throws Exception {
		if (quien != null) {
			peticion = peticion.header("Authorization", "Bearer " + jwt.generar(quien));
		}
		if (cuerpo != null) {
			peticion = peticion.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
		}
		return mvc.perform(peticion);
	}

	private ResultActions crear(String cuerpo) throws Exception {
		return enviar(post("/api/recompensas"), admin, cuerpo);
	}

	private long crearId(String cuerpo) throws Exception {
		String json = crear(cuerpo).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(json, "$.id")).longValue();
	}

	// ------------------------------------------------------------------ crear (RF-54, criterio 1)

	@Test
	void elAdministradorGuardaUnNivelConRecompensaUmbralYCosto() throws Exception {
		crear(descuento(base, base - 1))
				.andExpect(status().isCreated())
				.andExpect(header().exists("Location"))
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.nombre").value("10 % de descuento"))
				.andExpect(jsonPath("$.tipo").value("DESCUENTO_PORCENTAJE"))
				.andExpect(jsonPath("$.valor").value(10))
				.andExpect(jsonPath("$.puntosMinimos").value(base))
				.andExpect(jsonPath("$.costoPuntos").value(base - 1))
				.andExpect(jsonPath("$.usoUnico").value(false))
				.andExpect(jsonPath("$.activa").value(true));

		assertThat(auditoria.findAll()).anyMatch(r -> "RECOMPENSA_CREADA".equals(r.getTipoOperacion()));
	}

	@Test
	void unProductoGratisGuardaElProductoYValorCero() throws Exception {
		Producto galleta = producto(true);
		String cuerpo = """
				{"nombre":"Galleta gratis","tipo":"PRODUCTO_GRATIS","valor":5000,"productoGratisId":%d,
				 "puntosMinimos":%d,"costoPuntos":%d,"usoUnico":true}""".formatted(galleta.getId(), base, base);

		crear(cuerpo)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.productoGratisId").value(galleta.getId()))
				.andExpect(jsonPath("$.productoGratisNombre").value(galleta.getNombre()))
				.andExpect(jsonPath("$.valor").value(0))
				.andExpect(jsonPath("$.usoUnico").value(true));
	}

	@Test
	void elNivelSeAplicaEnCuantoSeGuardaYDejaDeAplicarseAlDesactivarlo() throws Exception {
		Cliente cliente = new Cliente();
		cliente.setNombre("Ana");
		cliente.setApellido("Pérez");
		cliente.setDocumento("RC" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
		cliente.setCelular("3001234567");
		cliente.setAceptoTratamientoDatos(true);
		cliente.setFechaAceptacionDatos(Instant.now());
		cliente.setPuntos(base);
		clientes.saveAndFlush(cliente);

		long id = crearId(descuento(base, 3));
		assertThat(recompensas.listarDisponibles(cliente.getId(), cliente.getPuntos(), LocalDate.now()))
				.extracting(Recompensa::getId).contains(id);

		enviar(post("/api/recompensas/" + id + "/desactivar"), admin, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.activa").value(false));
		assertThat(recompensas.listarDisponibles(cliente.getId(), cliente.getPuntos(), LocalDate.now()))
				.extracting(Recompensa::getId).doesNotContain(id);
	}

	// ------------------------------------------------------------------ umbral repetido (RF-54, criterio 2)

	@Test
	void unUmbralRepetidoEntreLosActivosSeRechaza() throws Exception {
		crearId(descuento(base, 1));

		crear(nivel("Otro", "DESCUENTO_VALOR", "2000", base, 1))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Ya existe un nivel para este umbral de puntos."))
				.andExpect(jsonPath("$.campos.puntosMinimos").value("Ya existe un nivel para este umbral de puntos."));
	}

	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	void crearYReactivarElMismoUmbralALaVezDevuelveUnSoloConflicto() throws Exception {
		base = 100_000;
		long desactivado = crearId(descuento(base, 1));
		enviar(post("/api/recompensas/" + desactivado + "/desactivar"), admin, null).andExpect(status().isOk());

		var comienzo = new CyclicBarrier(2);
		try (var hilos = Executors.newFixedThreadPool(2)) {
			var creacion = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return crear(descuento(base, 1)).andReturn().getResponse();
			});
			var activacion = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return enviar(post("/api/recompensas/" + desactivado + "/activar"), admin, null)
						.andReturn().getResponse();
			});
			var respuestaCreacion = creacion.get(20, TimeUnit.SECONDS);
			var respuestaActivacion = activacion.get(20, TimeUnit.SECONDS);
			if (respuestaCreacion.getStatus() == 201) {
				assertThat(respuestaActivacion.getStatus()).isEqualTo(409);
				assertThat(JsonPath.<String>read(respuestaActivacion.getContentAsString(), "$.campos.puntosMinimos"))
						.isEqualTo(RecompensaService.UMBRAL_REPETIDO);
			} else {
				assertThat(respuestaCreacion.getStatus()).isEqualTo(409);
				assertThat(respuestaActivacion.getStatus()).isEqualTo(200);
				assertThat(JsonPath.<String>read(respuestaCreacion.getContentAsString(), "$.campos.puntosMinimos"))
						.isEqualTo(RecompensaService.UMBRAL_REPETIDO);
			}
		}
		assertThat(recompensas.listarNiveles()).filteredOn(r -> r.isActiva() && r.getPuntosMinimos() == base)
				.hasSize(1);
	}

	@Test
	void unNivelDesactivadoNoBloqueaSuUmbralPeroNoSePuedeReactivarSiChoca() throws Exception {
		long viejo = crearId(descuento(base, 1));
		enviar(post("/api/recompensas/" + viejo + "/desactivar"), admin, null).andExpect(status().isOk());

		long nuevo = crearId(nivel("Nuevo", "DESCUENTO_VALOR", "2000", base, 1));

		enviar(post("/api/recompensas/" + viejo + "/activar"), admin, null)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Ya existe un nivel para este umbral de puntos."));
		enviar(post("/api/recompensas/" + nuevo + "/desactivar"), admin, null).andExpect(status().isOk());
		enviar(post("/api/recompensas/" + viejo + "/activar"), admin, null)
				.andExpect(status().isOk()).andExpect(jsonPath("$.activa").value(true));
	}

	@Test
	void alEditarSePuedeConservarElUmbralPeroNoTomarElDeOtro() throws Exception {
		long uno = crearId(descuento(base, 1));
		crearId(descuento(base + 1, 1));

		enviar(put("/api/recompensas/" + uno), admin, nivel("15 % de descuento", "DESCUENTO_PORCENTAJE", "15", base, 2))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nombre").value("15 % de descuento"))
				.andExpect(jsonPath("$.costoPuntos").value(2));
		enviar(put("/api/recompensas/" + uno), admin, descuento(base + 1, 1))
				.andExpect(status().isConflict());
		enviar(put("/api/recompensas/999999999"), admin, descuento(base + 2, 1)).andExpect(status().isNotFound());
	}

	// ------------------------------------------------------------------ datos inválidos

	@Test
	void losDatosIncompletosODeFormaIncorrectaSeRechazanConElCampo() throws Exception {
		crear("{}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.nombre").exists())
				.andExpect(jsonPath("$.campos.tipo").exists())
				.andExpect(jsonPath("$.campos.valor").exists())
				.andExpect(jsonPath("$.campos.puntosMinimos").exists())
				.andExpect(jsonPath("$.campos.costoPuntos").exists());
		crear(descuento(0, 0)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.campos.puntosMinimos").exists());
		crear(descuento(base, -1)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.campos.costoPuntos").exists());
		crear(nivel("X", "CUALQUIERA", "1", base, 1)).andExpect(status().isBadRequest());
	}

	@Test
	void elCostoSeConfiguraIndependientementeDelUmbral() throws Exception {
		crear(descuento(base, base + 1))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.puntosMinimos").value(base))
				.andExpect(jsonPath("$.costoPuntos").value(base + 1));
		crear(descuento(base + 1, 100_001))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.costoPuntos").exists());
	}

	@Test
	void elValorDebeTenerSentidoParaElTipo() throws Exception {
		crear(nivel("X", "DESCUENTO_PORCENTAJE", "0", base, 1)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.valor").exists());
		crear(nivel("X", "DESCUENTO_PORCENTAJE", "100.01", base, 1)).andExpect(status().isBadRequest());
		crear(nivel("X", "DESCUENTO_VALOR", "0", base, 1)).andExpect(status().isBadRequest());
		crear(nivel("X", "PRODUCTO_GRATIS", "0", base, 1)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.productoGratisId").exists());
		String inactivo = """
				{"nombre":"X","tipo":"PRODUCTO_GRATIS","valor":0,"productoGratisId":%d,
				 "puntosMinimos":%d,"costoPuntos":1}""".formatted(producto(false).getId(), base);
		crear(inactivo).andExpect(status().isBadRequest()).andExpect(jsonPath("$.campos.productoGratisId").exists());
		assertThat(recompensas.findAll()).noneMatch(r -> r.getPuntosMinimos() == base);
	}

	@Test
	void laFechaDeFinNoPuedeSerAnteriorALaDeInicio() throws Exception {
		String cuerpo = """
				{"nombre":"Temporada","tipo":"DESCUENTO_VALOR","valor":2000,"puntosMinimos":%d,"costoPuntos":1,
				 "vigenteDesde":"2026-12-10","vigenteHasta":"2026-12-01"}""".formatted(base);

		crear(cuerpo)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("La fecha de fin debe ser posterior a la de inicio."));
	}

	// ------------------------------------------------------------------ lectura y permisos

	@Test
	void elMeseroYElClienteSoloVenLosNivelesActivosYVigentes() throws Exception {
		long activo = crearId(descuento(base, 1));
		long apagado = crearId(descuento(base + 1, 1));
		enviar(post("/api/recompensas/" + apagado + "/desactivar"), admin, null).andExpect(status().isOk());
		String vencido = """
				{"nombre":"Vencido","tipo":"DESCUENTO_VALOR","valor":1000,"puntosMinimos":%d,"costoPuntos":1,
				 "vigenteDesde":"2020-01-01","vigenteHasta":"2020-01-31"}""".formatted(base + 2);
		long viejo = crearId(vencido);

		for (Usuario quien : new Usuario[] { mesero, clienteCuenta }) {
			String json = enviar(get("/api/recompensas"), quien, null).andExpect(status().isOk())
					.andReturn().getResponse().getContentAsString();
			java.util.List<Number> ids = JsonPath.read(json, "$[*].id");
			assertThat(ids).extracting(Number::longValue).contains(activo).doesNotContain(apagado, viejo);
			enviar(get("/api/recompensas/" + apagado), quien, null).andExpect(status().isNotFound());
		}
		String todas = enviar(get("/api/recompensas?todas=true"), admin, null).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		java.util.List<Number> ids = JsonPath.read(todas, "$[*].id");
		assertThat(ids).extracting(Number::longValue).contains(activo, apagado, viejo);
	}

	@Test
	void soloElAdministradorEscribeYVeLoDesactivado() throws Exception {
		long id = crearId(descuento(base, 1));

		for (Usuario quien : new Usuario[] { mesero, clienteCuenta }) {
			enviar(post("/api/recompensas"), quien, descuento(base + 1, 1)).andExpect(status().isForbidden());
			enviar(put("/api/recompensas/" + id), quien, descuento(base, 1)).andExpect(status().isForbidden());
			enviar(post("/api/recompensas/" + id + "/desactivar"), quien, null).andExpect(status().isForbidden());
			enviar(get("/api/recompensas?todas=true"), quien, null).andExpect(status().isForbidden());
		}
		for (Rol rol : new Rol[] { Rol.CAJERO, Rol.COCINERO }) {
			enviar(get("/api/recompensas"), cuenta(rol), null).andExpect(status().isForbidden());
		}
		enviar(get("/api/recompensas"), null, null).andExpect(status().isUnauthorized());
		assertThat(recompensas.findById(id).orElseThrow().isActiva()).isTrue();
	}

}
