package com.appresso.backend.comandas;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.converter.MessageConverter;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.appresso.backend.auth.JwtService;
import com.appresso.backend.comandas.ComandaService.ItemSolicitado;
import com.appresso.backend.inventario.Categoria;
import com.appresso.backend.inventario.CategoriaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoService;
import com.appresso.backend.tiemporeal.Destinos;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Prueba de rendimiento de 5.1.1 (SCRUM-113): <b>una comanda confirmada por el mesero aparece en cocina
 * en menos de 3 segundos en el 95 % de los casos</b>, y los productos agregados o eliminados y los
 * cambios de estado se señalan en el mismo plazo.
 *
 * <p>Simula un servicio con varios dispositivos de cocina conectados por WebSocket real ({@link
 * #DISPOSITIVOS}) y varios meseros trabajando a la vez ({@link #MESEROS} hilos) sobre {@link #COMANDAS}
 * comandas. Cada comanda hace el recorrido completo con commits reales: envío, producto agregado,
 * producto eliminado, en preparación, lista y cierre.</p>
 *
 * <p>Cada operación produce una <b>muestra por dispositivo</b>, medida como lo vive la pantalla:
 * desde que se pide el cambio hasta que el evento llegó a ese dispositivo, más lo que tarda la consulta
 * REST {@code GET /api/comandas/cocina} (por HTTP real) que la app hace al recibirlo. Además se comprueba
 * que esa consulta ya refleja el cambio y, con todas las comandas enviadas, que salen en orden de llegada
 * y con sus productos correctos.</p>
 *
 * <p>Corre en una sola máquina: mide el servidor y la pila de red local, no el Wi-Fi del local. La
 * medición con teléfonos reales se describe en docs/medicion-cocina.md.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CocinaRendimientoTest {

	/** Plazo y porcentaje del criterio de aceptación. */
	private static final long PLAZO_MS = 3_000;
	private static final double PORCENTAJE_MINIMO = 95.0;

	/** Pantallas de cocina conectadas a la vez. */
	private static final int DISPOSITIVOS = 5;
	/** Meseros (hilos) que trabajan a la vez. */
	private static final int MESEROS = 4;
	private static final int COMANDAS = 30;

	/** Si un evento no llega en este tiempo se cuenta como perdido (y fuera de plazo). */
	private static final long ESPERA_MAXIMA_MS = 10_000;

	private static final ThreadPoolTaskScheduler PLANIFICADOR = new ThreadPoolTaskScheduler();

	static {
		PLANIFICADOR.setPoolSize(2);
		PLANIFICADOR.setDaemon(true);
		PLANIFICADOR.setThreadNamePrefix("prueba-rendimiento-cocina-");
		PLANIFICADOR.initialize();
	}

	@Value("${local.server.port}")
	int puerto;

	@Autowired ComandaService comandaService;
	@Autowired ProductoService productoService;
	@Autowired MesaRepository mesas;
	@Autowired UsuarioRepository usuarios;
	@Autowired CategoriaRepository categorias;
	@Autowired SimpleBrokerMessageHandler broker;
	@Autowired TransactionTemplate transaccion;
	@Autowired JwtService jwt;
	@PersistenceContext EntityManager em;

	private final HttpClient http = HttpClient.newHttpClient();
	private final List<Dispositivo> dispositivos = new ArrayList<>();
	private final List<Long> comandaIds = Collections.synchronizedList(new ArrayList<>());
	private final List<Long> mesaIds = new ArrayList<>();
	private final List<Muestra> muestras = Collections.synchronizedList(new ArrayList<>());
	private final List<String> fallos = Collections.synchronizedList(new ArrayList<>());

	WebSocketStompClient cliente;
	Usuario mesero;
	Usuario cocinero;
	Usuario cajero;
	Categoria categoria;
	Producto cafe;
	Producto croissant;
	String tokenCocina;

	/** Lo que mide una operación en un dispositivo. {@code ms} es null si el evento nunca llegó. */
	record Muestra(String operacion, Long ms) {
	}

	/** Una pantalla de cocina: guarda cuándo recibió cada evento. */
	static final class Dispositivo {
		final Map<String, Long> llegadas = new ConcurrentHashMap<>();
	}

	@BeforeEach
	void preparar() {
		mesero = usuario(Rol.MESERO);
		cocinero = usuario(Rol.COCINERO);
		cajero = usuario(Rol.CAJERO);
		tokenCocina = jwt.generar(cocinero);

		categoria = new Categoria();
		categoria.setNombre("Rendimiento " + UUID.randomUUID());
		categorias.save(categoria);
		cafe = productoService.crear(categoria.getId(), "Café", null, new BigDecimal("4500.00"), 1_000, 3);
		croissant = productoService.crear(categoria.getId(), "Croissant", null, new BigDecimal("5500.00"), 1_000, 3);

		String sufijo = UUID.randomUUID().toString().substring(0, 6);
		for (int i = 1; i <= COMANDAS; i++) {
			Mesa m = new Mesa();
			m.setNombre("R" + sufijo + "-" + i);
			mesaIds.add(mesas.save(m).getId());
		}
	}

	@AfterEach
	void limpiar() {
		if (cliente != null) {
			cliente.stop();
		}
		transaccion.executeWithoutResult(estado -> {
			if (!comandaIds.isEmpty()) {
				for (String entidad : List.of("ItemEliminadoComanda", "HistorialComanda", "MovimientoInventario",
						"DetalleComanda")) {
					em.createQuery("delete from " + entidad + " x where x.comanda.id in :ids")
							.setParameter("ids", comandaIds).executeUpdate();
				}
				em.createQuery("delete from Comanda c where c.id in :ids").setParameter("ids", comandaIds)
						.executeUpdate();
			}
			em.createQuery("delete from MovimientoInventario m where m.producto.id in "
					+ "(select p.id from Producto p where p.categoria.id = :id)")
					.setParameter("id", categoria.getId()).executeUpdate();
			em.createQuery("delete from Mesa m where m.id in :ids").setParameter("ids", mesaIds).executeUpdate();
			em.createQuery("delete from Producto p where p.categoria.id = :id")
					.setParameter("id", categoria.getId()).executeUpdate();
			em.createQuery("delete from Categoria c where c.id = :id").setParameter("id", categoria.getId())
					.executeUpdate();
		});
		usuarios.deleteAllById(List.of(mesero.getId(), cocinero.getId(), cajero.getId()));
	}

	// ------------------------------------------------------------------ la prueba

	@Test
	void elNoventaYCincoPorCientoDeLosCambiosLlegaACocinaEnMenosDeTresSegundos() throws Exception {
		conectarDispositivos();

		// Los meseros abren las comandas (PENDIENTE): cocina aún no las ve, no se mide.
		for (int i = 0; i < COMANDAS; i++) {
			int n = i + 1;
			comandaIds.add(comandaService.crear(mesaIds.get(i), mesero.getId(),
					List.of(new ItemSolicitado(cafe.getId(), 2, "mesa " + n))).getId());
		}

		// 1. Los meseros las confirman a la vez: cada una debe aparecer en cocina.
		enParalelo(comandaIds, id -> medir("envío", id, clave(id, "COMANDA_ESTADO_CAMBIADO", "ENVIADA", ""),
				() -> comandaService.cambiarEstado(id, EstadoComanda.ENVIADA, mesero.getId()),
				c -> c.size() == 1 && "Pendiente".equals(c.get(0).get("estadoCocina"))));

		// Todas las enviadas aparecen en orden de llegada y con sus productos correctos.
		comprobarOrdenYProductos();

		// 2. Cada comanda sigue su curso, varias a la vez.
		enParalelo(comandaIds, this::recorrer);

		informarYComprobar();
	}

	/** Producto agregado, producto eliminado, en preparación, lista y cierre de una comanda. */
	private void recorrer(long id) throws Exception {
		medir("agregado", id, clave(id, "COMANDA_MODIFICADA", "ENVIADA", "agregado"),
				() -> comandaService.agregarProducto(id, new ItemSolicitado(croissant.getId(), 1, null), mesero.getId()),
				c -> tiene(c, "Croissant", "agregadoDespuesDeEnvio"));

		long linea = lineaDe(id, croissant.getId());
		medir("eliminado", id, clave(id, "COMANDA_MODIFICADA", "ENVIADA", "eliminado"),
				() -> comandaService.quitarProducto(id, linea, mesero.getId()),
				c -> tiene(c, "Croissant", "eliminado"));

		medir("en preparación", id, clave(id, "COMANDA_ESTADO_CAMBIADO", "EN_PREPARACION", ""),
				() -> comandaService.cambiarEstado(id, EstadoComanda.EN_PREPARACION, cocinero.getId()),
				c -> c.size() == 1 && "En preparación".equals(c.get(0).get("estadoCocina")));
		medir("lista", id, clave(id, "COMANDA_ESTADO_CAMBIADO", "LISTA", ""),
				() -> comandaService.cambiarEstado(id, EstadoComanda.LISTA, cocinero.getId()),
				c -> c.size() == 1 && "Lista".equals(c.get(0).get("estadoCocina")));
		medir("cierre", id, clave(id, "COMANDA_ESTADO_CAMBIADO", "CERRADA", ""),
				() -> comandaService.cambiarEstado(id, EstadoComanda.CERRADA, cajero.getId()),
				List::isEmpty);
	}

	// ------------------------------------------------------------------ medición

	/**
	 * Ejecuta {@code cambio} y registra una muestra por dispositivo: desde que se pidió hasta que el evento
	 * llegó a ese dispositivo, más lo que tarda la consulta REST que la pantalla hace al recibirlo.
	 * {@code visible} comprueba que esa consulta ya refleja el cambio (recibe lo que cocina ve de esta
	 * comanda: una lista vacía si no está).
	 */
	private void medir(String operacion, long comandaId, String clave, Runnable cambio,
			Predicate<List<Map<String, Object>>> visible) throws Exception {
		long inicio = System.nanoTime();
		cambio.run();
		long limite = inicio + TimeUnit.MILLISECONDS.toNanos(ESPERA_MAXIMA_MS);
		while (!todosRecibieron(clave) && System.nanoTime() < limite) {
			Thread.sleep(2);
		}

		long inicioConsulta = System.nanoTime();
		String json = consultarCocina();
		long consultaNanos = System.nanoTime() - inicioConsulta;
		List<Map<String, Object>> comanda = JsonPath.read(json, "$[?(@.id == " + comandaId + ")]");
		if (!visible.test(comanda)) {
			fallos.add(operacion + " de la comanda " + comandaId + ": la lista de cocina no lo refleja: " + comanda);
		}

		for (Dispositivo d : dispositivos) {
			Long llegada = d.llegadas.get(clave);
			Long ms = llegada == null ? null
					: TimeUnit.NANOSECONDS.toMillis(llegada - inicio + consultaNanos);
			muestras.add(new Muestra(operacion, ms));
		}
	}

	private boolean todosRecibieron(String clave) {
		return dispositivos.stream().allMatch(d -> d.llegadas.containsKey(clave));
	}

	/** Identifica un evento: comanda, tipo, estado y si agregó o quitó productos. */
	private static String clave(long comandaId, String tipo, String estado, String variante) {
		return comandaId + "|" + tipo + "|" + estado + "|" + variante;
	}

	private static String claveDe(String mensaje) {
		Number id = JsonPath.read(mensaje, "$.datos.comandaId");
		String tipo = JsonPath.read(mensaje, "$.tipo");
		String estado = JsonPath.read(mensaje, "$.datos.estado");
		List<?> agregados = JsonPath.read(mensaje, "$.datos.itemsAgregados");
		List<?> eliminados = JsonPath.read(mensaje, "$.datos.itemsEliminados");
		String variante = !agregados.isEmpty() ? "agregado" : !eliminados.isEmpty() ? "eliminado" : "";
		return clave(id.longValue(), tipo, estado, variante);
	}

	private static boolean tiene(List<Map<String, Object>> comanda, String producto, String marca) {
		if (comanda.size() != 1) {
			return false;
		}
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> items = (List<Map<String, Object>>) comanda.get(0).get("items");
		return items.stream().anyMatch(i -> producto.equals(i.get("producto")) && Boolean.TRUE.equals(i.get(marca)));
	}

	private long lineaDe(long comandaId, long productoId) throws Exception {
		List<Integer> ids = JsonPath.read(consultarCocina(), "$[?(@.id == " + comandaId
				+ ")].items[?(@.productoId == " + productoId + " && @.eliminado == false)].id");
		assertThat(ids).as("línea del producto %d en la comanda %d", productoId, comandaId).hasSize(1);
		return ids.get(0);
	}

	/** Con todas enviadas: salen todas, por hora de envío, y cada una con su producto y observación. */
	private void comprobarOrdenYProductos() throws Exception {
		List<Map<String, Object>> lista = JsonPath.read(consultarCocina(), "$[*]");
		Set<Long> nuestras = Set.copyOf(comandaIds);
		List<Map<String, Object>> propias = lista.stream()
				.filter(c -> nuestras.contains(((Number) c.get("id")).longValue()))
				.toList();
		assertThat(propias).as("todas las comandas enviadas están en cocina").hasSize(COMANDAS);

		List<Instant> llegadas = propias.stream().map(c -> Instant.parse((String) c.get("fechaEnvio"))).toList();
		assertThat(llegadas).as("en orden de llegada (hora de envío)").isSorted();

		for (Map<String, Object> c : propias) {
			long id = ((Number) c.get("id")).longValue();
			int n = comandaIds.indexOf(id) + 1;
			@SuppressWarnings("unchecked")
			List<Map<String, Object>> items = (List<Map<String, Object>>) c.get("items");
			assertThat(items).as("productos de la comanda %d", id).hasSize(1);
			assertThat(items.get(0)).containsEntry("producto", "Café").containsEntry("cantidad", 2)
					.containsEntry("observaciones", "mesa " + n).containsEntry("eliminado", false);
		}
	}

	private void informarYComprobar() {
		List<Muestra> todas = List.copyOf(muestras);
		long perdidas = todas.stream().filter(m -> m.ms() == null).count();
		List<Long> tiempos = todas.stream().map(Muestra::ms).filter(ms -> ms != null).sorted().toList();
		long bajoPlazo = tiempos.stream().filter(ms -> ms < PLAZO_MS).count();
		double porcentaje = todas.isEmpty() ? 0 : 100.0 * bajoPlazo / todas.size();

		System.out.printf(Locale.ROOT,
				"Rendimiento cocina (5.1.1): dispositivos=%d, meseros=%d, comandas=%d, muestras=%d, perdidas=%d, "
						+ "p50=%d ms, p95=%d ms, máximo=%d ms, bajo %d s: %.1f %%%n",
				DISPOSITIVOS, MESEROS, COMANDAS, todas.size(), perdidas, percentil(tiempos, 50), percentil(tiempos, 95),
				tiempos.isEmpty() ? -1 : tiempos.get(tiempos.size() - 1), PLAZO_MS / 1000, porcentaje);
		Map<String, List<Long>> porOperacion = todas.stream().filter(m -> m.ms() != null)
				.collect(Collectors.groupingBy(Muestra::operacion, LinkedHashMap::new,
						Collectors.mapping(Muestra::ms, Collectors.toList())));
		porOperacion.forEach((operacion, ms) -> {
			List<Long> orden = ms.stream().sorted().toList();
			System.out.printf(Locale.ROOT, "  %-15s n=%d p50=%d ms p95=%d ms máximo=%d ms%n", operacion, orden.size(),
					percentil(orden, 50), percentil(orden, 95), orden.get(orden.size() - 1));
		});

		assertThat(fallos).as("la lista de cocina refleja cada cambio").isEmpty();
		assertThat(todas).as("muestras: 6 operaciones por comanda y dispositivo").hasSize(6 * COMANDAS * DISPOSITIVOS);
		assertThat(perdidas).as("eventos que nunca llegaron").isZero();
		assertThat(porcentaje).as("porcentaje de cambios visibles en cocina en menos de 3 s").isGreaterThanOrEqualTo(
				PORCENTAJE_MINIMO);
		assertThat(percentil(tiempos, 95)).as("percentil 95 (ms)").isLessThan(PLAZO_MS);
	}

	/** Percentil por rango más cercano, como en la app (MedidorCocina). */
	static long percentil(List<Long> ordenados, int p) {
		if (ordenados.isEmpty()) {
			return -1;
		}
		int indice = (int) Math.ceil(p / 100.0 * ordenados.size());
		return ordenados.get(Math.max(1, Math.min(indice, ordenados.size())) - 1);
	}

	// ------------------------------------------------------------------ infraestructura

	@FunctionalInterface
	interface Tarea {
		void ejecutar(long comandaId) throws Exception;
	}

	/** Reparte las comandas entre {@link #MESEROS} hilos y espera a que terminen (propaga los errores). */
	private void enParalelo(List<Long> ids, Tarea tarea) throws Exception {
		ExecutorService meseros = Executors.newFixedThreadPool(MESEROS);
		try {
			List<Future<?>> pendientes = new ArrayList<>();
			for (Long id : List.copyOf(ids)) {
				pendientes.add(meseros.submit(() -> {
					tarea.ejecutar(id);
					return null;
				}));
			}
			for (Future<?> f : pendientes) {
				f.get(2, TimeUnit.MINUTES);
			}
		}
		finally {
			meseros.shutdownNow();
		}
	}

	private String consultarCocina() throws Exception {
		HttpRequest solicitud = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + "/api/comandas/cocina"))
				.header("Authorization", "Bearer " + tokenCocina)
				.GET()
				.build();
		HttpResponse<String> respuesta = http.send(solicitud, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		assertThat(respuesta.statusCode()).isEqualTo(200);
		return respuesta.body();
	}

	private void conectarDispositivos() throws Exception {
		cliente = new WebSocketStompClient(new StandardWebSocketClient());
		cliente.setMessageConverter(new TextoPlano());
		cliente.setTaskScheduler(PLANIFICADOR);
		int antes = suscripciones(Destinos.COMANDAS);
		for (int i = 0; i < DISPOSITIVOS; i++) {
			Dispositivo dispositivo = new Dispositivo();
			StompHeaders cabeceras = new StompHeaders();
			cabeceras.add("Authorization", "Bearer " + tokenCocina);
			var sesion = cliente.connectAsync("ws://localhost:" + puerto + Destinos.ENDPOINT + "/websocket",
					new WebSocketHttpHeaders(), cabeceras, new StompSessionHandlerAdapter() {
					}).get(5, TimeUnit.SECONDS);
			sesion.subscribe(Destinos.COMANDAS, new StompFrameHandler() {
				@Override
				public Type getPayloadType(StompHeaders headers) {
					return String.class;
				}

				@Override
				public void handleFrame(StompHeaders headers, Object payload) {
					long ahora = System.nanoTime();
					dispositivo.llegadas.putIfAbsent(claveDe((String) payload), ahora);
				}
			});
			dispositivos.add(dispositivo);
		}
		long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (suscripciones(Destinos.COMANDAS) < antes + DISPOSITIVOS && System.nanoTime() < limite) {
			Thread.sleep(10);
		}
		assertThat(suscripciones(Destinos.COMANDAS)).as("el broker registró las suscripciones")
				.isGreaterThanOrEqualTo(antes + DISPOSITIVOS);
	}

	private int suscripciones(String destino) {
		SimpMessageHeaderAccessor cabeceras = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
		cabeceras.setDestination(destino);
		Message<byte[]> sonda = MessageBuilder.createMessage(new byte[0], cabeceras.getMessageHeaders());
		return broker.getSubscriptionRegistry().findSubscriptions(sonda).size();
	}

	private Usuario usuario(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Rendimiento " + rol);
		u.setCorreo("rendimiento." + rol.name().toLowerCase() + "." + UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("no-se-usa-en-esta-prueba");
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	/** Entrega el cuerpo del mensaje tal cual llega (JSON como texto), sin interpretarlo. */
	private static final class TextoPlano implements MessageConverter {

		@Override
		public Object fromMessage(Message<?> message, Class<?> targetClass) {
			Object cuerpo = message.getPayload();
			return cuerpo instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(cuerpo);
		}

		@Override
		public Message<?> toMessage(Object payload, MessageHeaders headers) {
			return null;
		}

	}

}
