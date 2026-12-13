package com.appresso.backend.comandas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auth.JwtService;
import com.appresso.backend.inventario.Categoria;
import com.appresso.backend.inventario.CategoriaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.tiemporeal.ComandaEventoDatos;
import com.appresso.backend.tiemporeal.PublicadorTiempoReal;
import com.appresso.backend.tiemporeal.TipoEvento;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * SCRUM-148 (HU 5.2.1, RF-25): {@code PATCH /api/comandas/{id}/preparacion}. Solo cocinero y
 * administrador, solo ENVIADA → EN_PREPARACION → LISTA, y cada cambio queda en el historial con
 * usuario, fecha y hora, y se publica a los dispositivos conectados.
 */
@SpringBootTest
@Transactional
class PreparacionCocinaTest {

	private static final String CLAVE = "Clave-Segura-1";

	@MockitoBean
	PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired JdbcTemplate jdbc;
	@Autowired HistorialComandaRepository historial;
	@Autowired CategoriaRepository categorias;
	@Autowired ProductoRepository productos;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario mesero;
	Usuario cajero;
	Usuario cocinero;
	Usuario clienteApp;
	Mesa mesa;
	Producto cafe;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		mesero = cuenta(Rol.MESERO);
		cajero = cuenta(Rol.CAJERO);
		cocinero = cuenta(Rol.COCINERO);
		clienteApp = cuenta(Rol.CLIENTE);
		Mesa m = new Mesa();
		m.setNombre("M " + UUID.randomUUID().toString().substring(0, 8));
		mesa = mesas.saveAndFlush(m);
		Categoria categoria = new Categoria();
		categoria.setNombre("Cat " + UUID.randomUUID().toString().substring(0, 8));
		categorias.save(categoria);
		Producto p = new Producto();
		p.setCategoria(categoria);
		p.setNombre("Prod " + UUID.randomUUID().toString().substring(0, 8));
		p.setPrecio(new BigDecimal("4500.00"));
		p.setStockActual(10);
		p.setActivo(true);
		cafe = productos.save(p);
	}

	// ------------------------------------------------------------------ utilidades

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(rol.name().toLowerCase() + "." + UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash(codificador.encode(CLAVE));
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private MockHttpServletRequestBuilder como(MockHttpServletRequestBuilder peticion, Usuario quien) {
		return peticion.header("Authorization", "Bearer " + jwt.generar(quien));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder peticion, String cuerpo) {
		return peticion.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
	}

	/** Crea una comanda de 1 café, en su propia mesa (una mesa ocupada rechaza otra comanda), en PENDIENTE. */
	private long comandaPendiente() throws Exception {
		Mesa propia = new Mesa();
		propia.setNombre("M " + UUID.randomUUID().toString().substring(0, 8));
		propia = mesas.saveAndFlush(propia);
		String cuerpo = "{\"mesaId\":%d,\"items\":[{\"productoId\":%d,\"cantidad\":1,\"observaciones\":null}]}"
				.formatted(propia.getId(), cafe.getId());
		ResultActions r = mvc.perform(json(como(post("/api/comandas"), mesero), cuerpo)).andExpect(status().isCreated());
		return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	private long comandaEnviada() throws Exception {
		long id = comandaPendiente();
		mvc.perform(json(como(patch("/api/comandas/" + id + "/estado"), mesero), "{\"estado\":\"ENVIADA\"}"))
				.andExpect(status().isOk());
		return id;
	}

	private long comandaEn(EstadoComanda destino) throws Exception {
		long id = comandaEnviada();
		if (destino == EstadoComanda.EN_PREPARACION || destino == EstadoComanda.LISTA) {
			preparacion(id, "EN_PREPARACION", cocinero).andExpect(status().isOk());
		}
		if (destino == EstadoComanda.LISTA) {
			preparacion(id, "LISTA", cocinero).andExpect(status().isOk());
		}
		return id;
	}

	private ResultActions preparacion(long id, String estado, Usuario quien) throws Exception {
		return mvc.perform(json(como(patch("/api/comandas/" + id + "/preparacion"), quien),
				"{\"estado\":\"" + estado + "\"}"));
	}

	private EstadoComanda estadoDe(long id) {
		return comandas.findById(id).orElseThrow().getEstado();
	}

	private List<HistorialComanda> historialDe(long id) {
		return historial.findAll().stream().filter(h -> h.getComanda().getId().equals(id)).toList();
	}

	// ------------------------------------------------------------------ flujo permitido

	@Test
	void elCocineroIniciaYTerminaLaPreparacion() throws Exception {
		long id = comandaEnviada();

		preparacion(id, "EN_PREPARACION", cocinero).andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.estado").value("EN_PREPARACION"));
		assertThat(estadoDe(id)).isEqualTo(EstadoComanda.EN_PREPARACION);

		preparacion(id, "LISTA", cocinero).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("LISTA"));
		assertThat(estadoDe(id)).isEqualTo(EstadoComanda.LISTA);
	}

	@Test
	void elAdministradorTambienPuedeAvanzarLaPreparacion() throws Exception {
		long id = comandaEnviada();
		preparacion(id, "EN_PREPARACION", admin).andExpect(status().isOk());
		preparacion(id, "LISTA", admin).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("LISTA"));
	}

	// ------------------------------------------------------------------ transiciones bloqueadas

	@Test
	void cualquierOtraTransicionDesdeCocinaSeBloqueaYNoCambiaNada() throws Exception {
		long enviada = comandaEnviada();
		long enPreparacion = comandaEn(EstadoComanda.EN_PREPARACION);
		long lista = comandaEn(EstadoComanda.LISTA);
		long pendiente = comandaPendiente();
		clearInvocations(publicador);

		// saltarse un paso
		preparacion(enviada, "LISTA", cocinero).andExpect(status().isBadRequest());
		preparacion(pendiente, "EN_PREPARACION", cocinero).andExpect(status().isBadRequest());
		preparacion(pendiente, "LISTA", cocinero).andExpect(status().isBadRequest());
		// retroceder o repetir
		preparacion(enPreparacion, "EN_PREPARACION", cocinero).andExpect(status().isBadRequest());
		preparacion(lista, "EN_PREPARACION", cocinero).andExpect(status().isBadRequest());
		preparacion(lista, "LISTA", cocinero).andExpect(status().isBadRequest());
		// destinos que no son de cocina
		preparacion(enviada, "ENVIADA", cocinero).andExpect(status().isBadRequest());
		preparacion(enviada, "PENDIENTE", admin).andExpect(status().isBadRequest());
		preparacion(lista, "CERRADA", cocinero).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value(containsString("cocina")));
		preparacion(lista, "CERRADA", admin).andExpect(status().isBadRequest());

		assertThat(estadoDe(enviada)).isEqualTo(EstadoComanda.ENVIADA);
		assertThat(estadoDe(enPreparacion)).isEqualTo(EstadoComanda.EN_PREPARACION);
		assertThat(estadoDe(lista)).isEqualTo(EstadoComanda.LISTA);
		assertThat(estadoDe(pendiente)).isEqualTo(EstadoComanda.PENDIENTE);
		verify(publicador, never()).publicarComanda(any(), any());
	}

	@Test
	void unEstadoAusenteOInventadoEsUnaSolicitudInvalida() throws Exception {
		long id = comandaEnviada();
		mvc.perform(json(como(patch("/api/comandas/" + id + "/preparacion"), cocinero), "{}"))
				.andExpect(status().isBadRequest());
		mvc.perform(json(como(patch("/api/comandas/" + id + "/preparacion"), cocinero), "{\"estado\":\"HERVIDA\"}"))
				.andExpect(status().isBadRequest());
		assertThat(estadoDe(id)).isEqualTo(EstadoComanda.ENVIADA);
	}

	@Test
	void unaComandaInexistenteDa404() throws Exception {
		preparacion(999_999_999L, "EN_PREPARACION", cocinero).andExpect(status().isNotFound());
	}

	// ------------------------------------------------------------------ permisos

	@Test
	void elAvisoIncluyeComandasDeUnaJornadaAnteriorQueSiguenListas() throws Exception {
		long id = comandaEn(EstadoComanda.LISTA);
		long enPreparacion = comandaEn(EstadoComanda.EN_PREPARACION);
		jdbc.update("update comandas set fecha_creacion = ? where id = ?",
				Timestamp.from(Instant.now().minus(Duration.ofDays(2))), id);

		mvc.perform(como(get("/api/comandas").param("estado", "LISTA"), mesero))
				.andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + id + ")]").isEmpty());
		mvc.perform(como(get("/api/comandas/listas"), mesero))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.id == " + id + " && @.estado == 'LISTA')]").isNotEmpty())
				.andExpect(jsonPath("$[?(@.id == " + enPreparacion + ")]").isEmpty());

		mvc.perform(como(post("/api/comandas/{id}/cancelar", id), mesero)).andExpect(status().isOk());
		mvc.perform(como(get("/api/comandas/listas"), mesero))
				.andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + id + ")]").isEmpty());
	}

	@Test
	void soloMeseroYAdministradorPuedenConsultarLasComandasListasParaEntrega() throws Exception {
		for (Usuario autorizado : List.of(mesero, admin)) {
			mvc.perform(como(get("/api/comandas/listas"), autorizado)).andExpect(status().isOk());
		}
		for (Usuario otro : List.of(cocinero, cajero, clienteApp)) {
			mvc.perform(como(get("/api/comandas/listas"), otro)).andExpect(status().isForbidden());
		}
		mvc.perform(get("/api/comandas/listas")).andExpect(status().isUnauthorized());
	}

	@Test
	void soloCocineroYAdministradorPuedenUsarElEndpoint() throws Exception {
		long id = comandaEnviada();
		for (Usuario otro : List.of(mesero, cajero, clienteApp)) {
			preparacion(id, "EN_PREPARACION", otro).andExpect(status().isForbidden());
		}
		mvc.perform(json(patch("/api/comandas/" + id + "/preparacion"), "{\"estado\":\"EN_PREPARACION\"}"))
				.andExpect(status().isUnauthorized());
		assertThat(estadoDe(id)).isEqualTo(EstadoComanda.ENVIADA);
	}

	// ------------------------------------------------------------------ historial y tiempo real

	@Test
	void cadaCambioQuedaEnElHistorialConUsuarioFechaYHora() throws Exception {
		long id = comandaEnviada();
		Instant antes = Instant.now().minus(Duration.ofMinutes(1));

		preparacion(id, "EN_PREPARACION", cocinero).andExpect(status().isOk());
		preparacion(id, "LISTA", admin).andExpect(status().isOk());

		assertThat(historialDe(id)).anySatisfy(h -> {
			assertThat(h.getEstadoAnterior()).isEqualTo(EstadoComanda.ENVIADA);
			assertThat(h.getEstadoNuevo()).isEqualTo(EstadoComanda.EN_PREPARACION);
			assertThat(h.getDescripcion()).isEqualTo("Preparación iniciada");
			assertThat(h.getUsuario().getId()).isEqualTo(cocinero.getId());
			assertThat(h.getFecha()).isAfter(antes);
		}).anySatisfy(h -> {
			assertThat(h.getEstadoAnterior()).isEqualTo(EstadoComanda.EN_PREPARACION);
			assertThat(h.getEstadoNuevo()).isEqualTo(EstadoComanda.LISTA);
			assertThat(h.getDescripcion()).isEqualTo("Comanda lista");
			assertThat(h.getUsuario().getId()).isEqualTo(admin.getId());
			assertThat(h.getFecha()).isAfter(antes);
		});
	}

	@Test
	void cadaCambioSePublicaALosDispositivos() throws Exception {
		long id = comandaEnviada();
		clearInvocations(publicador);

		preparacion(id, "EN_PREPARACION", cocinero).andExpect(status().isOk());
		preparacion(id, "LISTA", cocinero).andExpect(status().isOk());

		ArgumentCaptor<ComandaEventoDatos> datos = ArgumentCaptor.forClass(ComandaEventoDatos.class);
		verify(publicador, org.mockito.Mockito.times(2)).publicarComanda(eq(TipoEvento.COMANDA_ESTADO_CAMBIADO),
				datos.capture());
		assertThat(datos.getAllValues()).extracting(ComandaEventoDatos::estado)
				.containsExactly("EN_PREPARACION", "LISTA");
		assertThat(datos.getAllValues()).extracting(ComandaEventoDatos::estadoAnterior)
				.containsExactly("ENVIADA", "EN_PREPARACION");
		assertThat(datos.getAllValues()).allSatisfy(d -> assertThat(d.comandaId()).isEqualTo(id));
	}
}
