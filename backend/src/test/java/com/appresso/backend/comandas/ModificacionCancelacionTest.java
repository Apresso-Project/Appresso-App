package com.appresso.backend.comandas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
import com.appresso.backend.inventario.MovimientoInventario;
import com.appresso.backend.inventario.MovimientoInventarioRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.inventario.TipoMovimientoInventario;
import com.appresso.backend.tiemporeal.ComandaEventoDatos;
import com.appresso.backend.tiemporeal.PublicadorTiempoReal;
import com.appresso.backend.tiemporeal.TipoEvento;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * SCRUM-121 (HU 4.2.2): modificar una comanda ya creada (agregar y quitar productos) y cancelarla,
 * con la cadena de seguridad real. Comprueba que lo que ya está en preparación no se toca, que el
 * stock y el total quedan bien, que cocina se entera y que la comanda cancelada sale de cocina.
 *
 * Precios: café 4500.00 y pan 2500.25; cada producto arranca con 10 unidades. La comanda base es
 * de 2 cafés (9000.00).
 */
@SpringBootTest
@Transactional
class ModificacionCancelacionTest {

	private static final String CLAVE = "Clave-Segura-1";

	@MockitoBean
	PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired HistorialComandaRepository historial;
	@Autowired CategoriaRepository categorias;
	@Autowired ProductoRepository productos;
	@Autowired MovimientoInventarioRepository movimientos;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario mesero;
	Usuario cajero;
	Usuario cocinero;
	Mesa mesa;
	Producto cafe;
	Producto pan;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		mesero = cuenta(Rol.MESERO);
		cajero = cuenta(Rol.CAJERO);
		cocinero = cuenta(Rol.COCINERO);
		mesa = nuevaMesa();
		Categoria categoria = new Categoria();
		categoria.setNombre(unico("Cat"));
		categorias.save(categoria);
		cafe = producto(categoria, "4500.00");
		pan = producto(categoria, "2500.25");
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

	private static String unico(String base) {
		return base + " " + UUID.randomUUID().toString().substring(0, 8);
	}

	private Mesa nuevaMesa() {
		Mesa m = new Mesa();
		m.setNombre(unico("M"));
		return mesas.saveAndFlush(m);
	}

	private Producto producto(Categoria categoria, String precio) {
		Producto p = new Producto();
		p.setCategoria(categoria);
		p.setNombre(unico("Prod"));
		p.setPrecio(new BigDecimal(precio));
		p.setStockActual(10);
		p.setActivo(true);
		return productos.save(p);
	}

	private MockHttpServletRequestBuilder como(MockHttpServletRequestBuilder peticion, Usuario quien) {
		return peticion.header("Authorization", "Bearer " + jwt.generar(quien));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder peticion, String cuerpo) {
		return peticion.contentType(MediaType.APPLICATION_JSON).content(cuerpo);
	}

	private static String item(Producto p, int cantidad, String observaciones) {
		return "{\"productoId\":%d,\"cantidad\":%d,\"observaciones\":%s}".formatted(p.getId(), cantidad,
				observaciones == null ? "null" : "\"" + observaciones + "\"");
	}

	private static String items(String... items) {
		return "{\"items\":[" + String.join(",", items) + "]}";
	}

	private long comandaDe2Cafes() throws Exception {
		return comandaDe2Cafes(mesa);
	}

	private long comandaDe2Cafes(Mesa enMesa) throws Exception {
		String cuerpo = "{\"mesaId\":%d,\"items\":[%s]}".formatted(enMesa.getId(), item(cafe, 2, null));
		ResultActions r = mvc.perform(json(como(post("/api/comandas"), mesero), cuerpo)).andExpect(status().isCreated());
		return ((Number) JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id")).longValue();
	}

	/** Lleva la comanda hasta {@code destino} desde su estado actual, paso a paso (como administrador). */
	private void llevarA(long id, EstadoComanda destino) throws Exception {
		EstadoComanda actual = guardada(id).getEstado();
		for (EstadoComanda e : List.of(EstadoComanda.ENVIADA, EstadoComanda.EN_PREPARACION, EstadoComanda.LISTA)) {
			if (e.ordinal() <= actual.ordinal()) {
				continue;
			}
			mvc.perform(json(como(patch("/api/comandas/" + id + "/estado"), admin), "{\"estado\":\"" + e + "\"}"))
					.andExpect(status().isOk());
			if (e == destino) {
				return;
			}
		}
	}

	private ResultActions agregar(long id, Usuario quien, String cuerpo) throws Exception {
		return mvc.perform(json(como(post("/api/comandas/" + id + "/productos"), quien), cuerpo));
	}

	private ResultActions quitar(long id, long lineaId, Usuario quien) throws Exception {
		return mvc.perform(como(delete("/api/comandas/" + id + "/lineas/" + lineaId), quien));
	}

	private ResultActions cancelar(long id, Usuario quien, String cuerpo) throws Exception {
		MockHttpServletRequestBuilder p = como(post("/api/comandas/" + id + "/cancelar"), quien);
		return mvc.perform(cuerpo == null ? p : json(p, cuerpo));
	}

	private Comanda guardada(long id) {
		return comandas.findById(id).orElseThrow();
	}

	private int stock(Producto p) {
		return productos.findById(p.getId()).orElseThrow().getStockActual();
	}

	private DetalleComanda lineaDe(long id, Producto p) {
		return guardada(id).getDetalles().stream().filter(d -> d.getProducto().getId().equals(p.getId())).findFirst()
				.orElseThrow();
	}

	private List<MovimientoInventario> movimientosDe(long comandaId, TipoMovimientoInventario tipo) {
		return movimientos.findAll().stream()
				.filter(m -> m.getComanda() != null && m.getComanda().getId().equals(comandaId) && m.getTipo() == tipo)
				.toList();
	}

	private List<HistorialComanda> historialDe(long comandaId) {
		return historial.findAll().stream().filter(h -> h.getComanda().getId().equals(comandaId)).toList();
	}

	private ComandaEventoDatos evento(TipoEvento tipo) {
		ArgumentCaptor<ComandaEventoDatos> datos = ArgumentCaptor.forClass(ComandaEventoDatos.class);
		verify(publicador).publicarComanda(eq(tipo), datos.capture());
		return datos.getValue();
	}

	// ------------------------------------------------------------------ agregar productos (SCRUM-119)

	@Test
	void agregarAUnaComandaEnviadaMarcaLasLineasNuevasDescuentaStockYRecalculaElTotal() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.ENVIADA);
		assertThat(stock(cafe)).isEqualTo(8);
		clearInvocations(publicador);

		agregar(id, mesero, items(item(pan, 1, "tostado")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("ENVIADA"))
				.andExpect(jsonPath("$.lineas", hasSize(2)))
				.andExpect(jsonPath("$.lineas[0].agregadoDespuesDeEnvio").value(false))
				.andExpect(jsonPath("$.lineas[1].productoId").value(pan.getId()))
				.andExpect(jsonPath("$.lineas[1].observaciones").value("tostado"))
				.andExpect(jsonPath("$.lineas[1].agregadoDespuesDeEnvio").value(true))
				.andExpect(jsonPath("$.lineas[1].id").isNumber())
				.andExpect(jsonPath("$.subtotal").value(11500.25))
				.andExpect(jsonPath("$.total").value(11500.25));

		assertThat(stock(pan)).isEqualTo(9);
		assertThat(stock(cafe)).isEqualTo(8);
		ComandaEventoDatos datos = evento(TipoEvento.COMANDA_MODIFICADA);
		assertThat(datos.total()).isEqualByComparingTo("11500.25");
		assertThat(datos.itemsAgregados()).singleElement()
				.satisfies(i -> assertThat(i.productoId()).isEqualTo(pan.getId()));
	}

	@Test
	void agregarEnPreparacionNoAlteraLasLineasQueLaCocinaYaEstaPreparando() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.EN_PREPARACION);
		DetalleComanda original = lineaDe(id, cafe);
		Long idOriginal = original.getId();

		agregar(id, admin, items(item(cafe, 1, null), item(pan, 2, null)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("EN_PREPARACION"))
				.andExpect(jsonPath("$.lineas", hasSize(3)))
				.andExpect(jsonPath("$.lineas[0].id").value(idOriginal))
				.andExpect(jsonPath("$.lineas[0].cantidad").value(2))
				.andExpect(jsonPath("$.lineas[0].agregadoDespuesDeEnvio").value(false))
				.andExpect(jsonPath("$.total").value(18500.50));

		// El café que se pide de nuevo va en una línea aparte: la que cocina ya preparaba sigue igual.
		assertThat(stock(cafe)).isEqualTo(7);
		assertThat(stock(pan)).isEqualTo(8);
	}

	@Test
	void agregarAUnaComandaListaSeRechazaSinCambiarLineasStockNiTotal() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.LISTA);
		BigDecimal total = guardada(id).getTotal();
		int existencias = stock(pan);
		clearInvocations(publicador);

		for (Usuario quien : List.of(mesero, admin)) {
			agregar(id, quien, items(item(pan, 1, null)))
					.andExpect(status().isConflict())
					.andExpect(jsonPath("$.mensaje").value(containsString("ya está lista")));
		}

		assertThat(guardada(id).getEstado()).isEqualTo(EstadoComanda.LISTA);
		assertThat(guardada(id).getDetalles()).hasSize(1);
		assertThat(guardada(id).getTotal()).isEqualByComparingTo(total);
		assertThat(stock(pan)).isEqualTo(existencias);
		verify(publicador, never()).publicarComanda(eq(TipoEvento.COMANDA_MODIFICADA), any());
	}

	@Test
	void laModificacionRequiereUnaComandaEnviada() throws Exception {
		long id = comandaDe2Cafes();

		agregar(id, mesero, items(item(pan, 1, null)))
				.andExpect(status().isConflict());
		quitar(id, lineaDe(id, cafe).getId(), mesero).andExpect(status().isConflict());
		assertThat(guardada(id).getDetalles()).hasSize(1);
		assertThat(stock(pan)).isEqualTo(10);
		assertThat(stock(cafe)).isEqualTo(10);
	}

	@Test
	void noSePuedeAgregarAUnaComandaCerradaNiSinProductos() throws Exception {
		long id = comandaDe2Cafes();

		agregar(id, mesero, items()).andExpect(status().isBadRequest());
		agregar(id, mesero, "{}").andExpect(status().isBadRequest());
		agregar(id, mesero, items(item(pan, 0, null))).andExpect(status().isBadRequest());

		cancelar(id, mesero, null).andExpect(status().isOk());
		agregar(id, mesero, items(item(pan, 1, null)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(containsString("cerrada")));
		agregar(999_999_999L, mesero, items(item(pan, 1, null))).andExpect(status().isNotFound());
	}

	@Test
	void agregarMasDeLoQueHayEnStockSeRechaza() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.ENVIADA);

		agregar(id, mesero, items(item(pan, 11, null))).andExpect(status().isConflict());
	}

	// ------------------------------------------------------------------ quitar productos (SCRUM-119)

	@Test
	void quitarConservaLaConstanciaParaCocinaYElEvento() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.ENVIADA);
		agregar(id, mesero, items(item(pan, 1, "tostado"))).andExpect(status().isOk());
		long lineaPan = lineaDe(id, pan).getId();
		clearInvocations(publicador);

		quitar(id, lineaPan, mesero)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.lineas", hasSize(1)))
				.andExpect(jsonPath("$.lineas[0].productoId").value(cafe.getId()))
				.andExpect(jsonPath("$.total").value(9000.00));

		assertThat(stock(pan)).isEqualTo(10);
		assertThat(guardada(id).getDetalles()).hasSize(1);
		ComandaEventoDatos datos = evento(TipoEvento.COMANDA_MODIFICADA);
		assertThat(datos.itemsAgregados()).isEmpty();
		assertThat(datos.itemsEliminados()).singleElement().satisfies(item -> {
			assertThat(item.productoId()).isEqualTo(pan.getId());
			assertThat(item.cantidad()).isEqualTo(1);
			assertThat(item.observaciones()).isEqualTo("tostado");
		});
		assertThat(datos.total()).isEqualByComparingTo("9000.00");
		mvc.perform(como(get("/api/comandas/cocina"), cocinero))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].id").value(id))
				.andExpect(jsonPath("$[0].items", hasSize(2)))
				.andExpect(jsonPath("$[0].items[0].eliminado").value(false))
				.andExpect(jsonPath("$[0].items[1].id").isNumber())
				.andExpect(jsonPath("$[0].items[1].productoId").value(pan.getId()))
				.andExpect(jsonPath("$[0].items[1].eliminado").value(true))
				.andExpect(jsonPath("$[0].items[1].observaciones").value("tostado"));
	}

	@Test
	void quitarEnEnviadaDevuelveElStockYQuedaEnElHistorial() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.ENVIADA);
		agregar(id, mesero, items(item(pan, 3, null))).andExpect(status().isOk());
		assertThat(stock(pan)).isEqualTo(7);

		quitar(id, lineaDe(id, pan).getId(), mesero).andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(9000.00));

		assertThat(stock(pan)).isEqualTo(10);
		assertThat(movimientosDe(id, TipoMovimientoInventario.ENTRADA_MANUAL)).singleElement()
				.satisfies(m -> assertThat(m.getCantidad()).isEqualTo(3));
		assertThat(historialDe(id)).anySatisfy(h -> assertThat(h.getDescripcion()).startsWith("Producto quitado"));
	}

	@Test
	void unaComandaEnPreparacionOListaAdmiteRetirosHastaLaUltimaLinea() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.EN_PREPARACION);
		agregar(id, mesero, items(item(pan, 1, null))).andExpect(status().isOk());
		long lineaPan = lineaDe(id, pan).getId();

		quitar(id, lineaPan, mesero)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.total").value(9000.00));
		assertThat(stock(pan)).isEqualTo(10);

		llevarA(id, EstadoComanda.LISTA);
		quitar(id, lineaDe(id, cafe).getId(), admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.lineas").isEmpty())
				.andExpect(jsonPath("$.total").value(0))
				.andExpect(jsonPath("$.estado").value("LISTA"));
		assertThat(stock(cafe)).isEqualTo(10);
		cancelar(id, admin, null).andExpect(status().isOk());
		assertThat(stock(cafe)).isEqualTo(10);
		assertThat(stock(pan)).isEqualTo(10);
	}

	@Test
	void unaLineaQueNoEsDeLaComandaDa404() throws Exception {
		long id = comandaDe2Cafes();
		long otra = comandaDe2Cafes(nuevaMesa());
		llevarA(id, EstadoComanda.ENVIADA);
		llevarA(otra, EstadoComanda.ENVIADA);
		long lineaCafe = lineaDe(id, cafe).getId();

		quitar(otra, lineaCafe, mesero).andExpect(status().isNotFound());
		quitar(id, 999_999_999L, mesero).andExpect(status().isNotFound());
		assertThat(guardada(id).getDetalles()).hasSize(1);
		verify(publicador, never()).publicarComanda(eq(TipoEvento.COMANDA_MODIFICADA), any());
	}

	// ------------------------------------------------------------------ cancelar (SCRUM-120)

	@Test
	void cancelarUnaComandaEnviadaDevuelveStockLiberaLaMesaYLaSacaDeCocina() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.ENVIADA);
		agregar(id, mesero, items(item(pan, 1, null))).andExpect(status().isOk());
		assertThat(comandas.findParaCocina(CocinaService.ESTADOS_EN_COCINA)).extracting(Comanda::getId).contains(id);
		clearInvocations(publicador);

		cancelar(id, mesero, "{\"motivo\":\"El cliente se fue\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.estado").value("CERRADA"));

		assertThat(stock(cafe)).isEqualTo(10);
		assertThat(stock(pan)).isEqualTo(10);
		assertThat(mesas.findById(mesa.getId()).orElseThrow().getEstado()).isEqualTo(EstadoMesa.DISPONIBLE);
		assertThat(comandas.findParaCocina(CocinaService.ESTADOS_EN_COCINA)).extracting(Comanda::getId).doesNotContain(id);
		assertThat(movimientosDe(id, TipoMovimientoInventario.ENTRADA_MANUAL)).hasSize(2)
				.allSatisfy(m -> assertThat(m.getJustificacion()).isEqualTo("Cancelación de la comanda " + id));
		assertThat(historialDe(id)).anySatisfy(h -> {
			assertThat(h.getEstadoAnterior()).isEqualTo(EstadoComanda.ENVIADA);
			assertThat(h.getEstadoNuevo()).isEqualTo(EstadoComanda.CERRADA);
			assertThat(h.getDescripcion()).isEqualTo("Comanda cancelada: El cliente se fue");
		});
		ComandaEventoDatos datos = evento(TipoEvento.COMANDA_CANCELADA);
		assertThat(datos.comandaId()).isEqualTo(id);
		assertThat(datos.estado()).isEqualTo("CERRADA");
		assertThat(datos.estadoAnterior()).isEqualTo("ENVIADA");
		verify(publicador, never()).publicarComanda(eq(TipoEvento.COMANDA_ESTADO_CAMBIADO), any());
	}

	@Test
	void cancelarEnPreparacionTambienDevuelveLoAgregadoDespuesDelEnvio() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.EN_PREPARACION);
		agregar(id, mesero, items(item(pan, 2, null))).andExpect(status().isOk());
		assertThat(stock(pan)).isEqualTo(8);

		cancelar(id, admin, null).andExpect(status().isOk());

		assertThat(stock(cafe)).isEqualTo(10);
		assertThat(stock(pan)).isEqualTo(10);
		assertThat(historialDe(id)).anySatisfy(h -> assertThat(h.getDescripcion()).isEqualTo("Comanda cancelada"));
	}

	@Test
	void cancelarUnaComandaPendienteNoMueveStock() throws Exception {
		long id = comandaDe2Cafes();

		cancelar(id, mesero, "{}").andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CERRADA"));

		assertThat(stock(cafe)).isEqualTo(10);
		assertThat(movimientosDe(id, TipoMovimientoInventario.ENTRADA_MANUAL)).isEmpty();
		assertThat(guardada(id).getMesa().getEstado()).isEqualTo(EstadoMesa.DISPONIBLE);
	}

	@Test
	void elCambioGenericoNoPuedeCerrarYUnaCanceladaNoAdmitePago() throws Exception {
		long id = comandaDe2Cafes();
		llevarA(id, EstadoComanda.LISTA);
		clearInvocations(publicador);

		for (Usuario quien : List.of(admin, cajero, mesero)) {
			mvc.perform(json(como(patch("/api/comandas/" + id + "/estado"), quien), "{\"estado\":\"CERRADA\"}"))
					.andExpect(status().isBadRequest());
		}
		assertThat(guardada(id).getEstado()).isEqualTo(EstadoComanda.LISTA);
		assertThat(stock(cafe)).isEqualTo(8);
		assertThat(mesas.findById(mesa.getId()).orElseThrow().getEstado()).isEqualTo(EstadoMesa.OCUPADA);
		verify(publicador, never()).publicarComanda(any(), any());

		cancelar(id, mesero, null).andExpect(status().isOk());
		mvc.perform(json(como(post("/api/pagos/efectivo"), cajero), "{\"comandaId\":" + id + "}"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(containsString("cancelada")));
		assertThat(stock(cafe)).isEqualTo(10);
	}

	@Test
	void unaComandaCerradaNoSeCancelaNiSeModifica() throws Exception {
		long id = comandaDe2Cafes();
		cancelar(id, mesero, null).andExpect(status().isOk());
		clearInvocations(publicador);

		cancelar(id, mesero, null)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(containsString("cerrada")));
		agregar(id, mesero, items(item(pan, 1, null))).andExpect(status().isConflict());
		quitar(id, guardada(id).getDetalles().get(0).getId(), mesero).andExpect(status().isConflict());
		verify(publicador, never()).publicarComanda(any(), any());
	}

	@Test
	void unMotivoMuyLargoSeRechaza() throws Exception {
		long id = comandaDe2Cafes();

		cancelar(id, mesero, "{\"motivo\":\"" + "x".repeat(201) + "\"}").andExpect(status().isBadRequest());
		assertThat(guardada(id).getEstado()).isEqualTo(EstadoComanda.PENDIENTE);
	}

	// ------------------------------------------------------------------ permisos

	@Test
	void cocineroYCajeroNoPuedenModificarNiCancelar() throws Exception {
		long id = comandaDe2Cafes();
		long linea = lineaDe(id, cafe).getId();

		for (Usuario quien : List.of(cocinero, cajero)) {
			agregar(id, quien, items(item(pan, 1, null))).andExpect(status().isForbidden());
			quitar(id, linea, quien).andExpect(status().isForbidden());
			cancelar(id, quien, null).andExpect(status().isForbidden());
		}
		mvc.perform(post("/api/comandas/" + id + "/cancelar")).andExpect(status().isUnauthorized());
		assertThat(guardada(id).getEstado()).isEqualTo(EstadoComanda.PENDIENTE);
	}
}
