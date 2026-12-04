package com.appresso.backend.comandas;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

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
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.http.MediaType;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import com.appresso.backend.auth.JwtService;
import com.appresso.backend.comandas.ComandaService.ItemSolicitado;
import com.appresso.backend.inventario.Categoria;
import com.appresso.backend.inventario.CategoriaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.inventario.ProductoService;
import com.appresso.backend.tiemporeal.Destinos;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Criterio de 5.2.1 (SCRUM-151, RF-26, RNF-02): cuando el cocinero marca una comanda «en preparación» o
 * «lista», el dispositivo del mesero la ve en menos de 3 segundos, sin recargar.
 *
 * <p>Levanta el servidor y conecta un cliente STOMP real con el rol de mesero. El cocinero cambia el estado
 * por la API real ({@code PATCH /api/comandas/{id}/preparacion}, con commit real). Se mide desde que se pide el
 * cambio hasta que llegó el evento al mesero <b>y</b> la lista REST que usa su aviso
 * ({@code GET /api/comandas?estado=LISTA}) ya la muestra, que es lo que hace la app. Se repite con varias
 * comandas y se exige que **todas** queden bajo el plazo (más estricto que el 95 % de RNF-02).</p>
 *
 * <p>Corre en una sola máquina: mide el servidor, no la red del local ni el teléfono. Esos dos tramos se
 * miden en el dispositivo con {@code MedidorCocina} (ver docs/medicion-cocina.md). Los datos se guardan de
 * verdad y la prueba los borra al terminar.</p>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AvisoMeseroTiempoRealTest {

	/** Plazo del criterio de aceptación. */
	private static final long PLAZO_MS = 3_000;

	/** Cuántas comandas se recorren (cada una da dos muestras: en preparación y lista). */
	private static final int COMANDAS = 8;

	private static final ThreadPoolTaskScheduler PLANIFICADOR = new ThreadPoolTaskScheduler();

	static {
		PLANIFICADOR.setPoolSize(2);
		PLANIFICADOR.setDaemon(true);
		PLANIFICADOR.setThreadNamePrefix("prueba-aviso-");
		PLANIFICADOR.initialize();
	}

	@Value("${local.server.port}")
	int puerto;

	@Autowired WebApplicationContext context;
	@Autowired ComandaService comandaService;
	@Autowired ProductoService productoService;
	@Autowired MesaRepository mesas;
	@Autowired UsuarioRepository usuarios;
	@Autowired CategoriaRepository categorias;
	@Autowired ProductoRepository productos;
	@Autowired SimpleBrokerMessageHandler broker;
	@Autowired TransactionTemplate transaccion;
	@Autowired JwtService jwt;
	@PersistenceContext EntityManager em;

	MockMvc mvc;
	WebSocketStompClient cliente;
	Usuario mesero;
	Usuario cocinero;
	Categoria categoria;
	Producto cafe;
	final List<Mesa> mesasCreadas = new ArrayList<>();
	final List<Long> comandasCreadas = new ArrayList<>();

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		mesero = usuario(Rol.MESERO);
		cocinero = usuario(Rol.COCINERO);
		categoria = new Categoria();
		categoria.setNombre("Aviso " + UUID.randomUUID());
		categorias.save(categoria);
		cafe = productoService.crear(categoria.getId(), "Café", "Americano", new BigDecimal("4500.00"), 100, 3);
	}

	/** Borra lo que la prueba guardó de verdad, de lo más dependiente a lo menos. */
	@AfterEach
	void limpiar() {
		if (cliente != null) {
			cliente.stop();
		}
		transaccion.executeWithoutResult(estado -> {
			em.createQuery("delete from MovimientoInventario m where m.producto.id = :id")
					.setParameter("id", cafe.getId()).executeUpdate();
			for (Long id : comandasCreadas) {
				em.createQuery("delete from HistorialComanda h where h.comanda.id = :id").setParameter("id", id)
						.executeUpdate();
				em.createQuery("delete from DetalleComanda d where d.comanda.id = :id").setParameter("id", id)
						.executeUpdate();
				em.createQuery("delete from ItemEliminadoComanda i where i.comanda.id = :id").setParameter("id", id)
						.executeUpdate();
				em.createQuery("delete from Comanda c where c.id = :id").setParameter("id", id).executeUpdate();
			}
			for (Mesa m : mesasCreadas) {
				em.createQuery("delete from Mesa m where m.id = :id").setParameter("id", m.getId()).executeUpdate();
			}
			em.createQuery("delete from Producto p where p.categoria.id = :id")
					.setParameter("id", categoria.getId()).executeUpdate();
			em.createQuery("delete from Categoria c where c.id = :id").setParameter("id", categoria.getId())
					.executeUpdate();
		});
		usuarios.deleteAllById(List.of(mesero.getId(), cocinero.getId()));
	}

	// ------------------------------------------------------------------ la prueba

	@Test
	void elMeseroVeLaComandaListaEnMenosDeTresSegundosSinRecargar() throws Exception {
		BlockingQueue<String> eventos = new LinkedBlockingQueue<>();
		StompSession dispositivoDelMesero = conectar(mesero);
		suscribir(dispositivoDelMesero, Destinos.COMANDAS, eventos::add);

		List<Long> muestras = new ArrayList<>();
		for (int i = 0; i < COMANDAS; i++) {
			long id = comandaEnviada();
			assertThat(listas(mesero)).as("aún no hay aviso para la comanda " + id).noneMatch(c -> esDe(c, id));
			eventos.clear();

			// El cocinero inicia la preparación: el mesero ve el cambio de estado.
			long inicio = System.nanoTime();
			preparacion(id, "EN_PREPARACION");
			esperarEvento(eventos, id, "EN_PREPARACION");
			muestras.add(milisDesde(inicio));

			// El cocinero la marca lista: llega el evento y el aviso del mesero ya la incluye.
			inicio = System.nanoTime();
			preparacion(id, "LISTA");
			String evento = esperarEvento(eventos, id, "LISTA");
			List<Map<String, Object>> avisos = listas(mesero);
			muestras.add(milisDesde(inicio));

			assertThat(JsonPath.<Integer>read(evento, "$.datos.mesaId")).isNotNull();
			assertThat(avisos).as("el aviso del mesero incluye la comanda " + id).anyMatch(c -> esDe(c, id));
			Map<String, Object> aviso = avisos.stream().filter(c -> esDe(c, id)).findFirst().orElseThrow();
			assertThat(aviso).containsEntry("mesaNombre", mesasCreadas.get(i).getNombre());
		}

		long maximo = muestras.stream().mapToLong(Long::longValue).max().orElseThrow();
		long p95 = percentil95(muestras);
		System.out.printf("Aviso al mesero (ms), n=%d: p95=%d, máximo=%d, muestras=%s%n", muestras.size(), p95, maximo,
				muestras);
		assertThat(muestras).hasSize(COMANDAS * 2);
		assertThat(maximo).as("el peor tiempo hasta que el mesero lo ve (ms)").isLessThan(PLAZO_MS);
	}

	// ------------------------------------------------------------------ ayudas

	/** Una comanda de un café en su propia mesa, ya enviada a cocina. */
	private long comandaEnviada() throws Exception {
		Mesa mesa = new Mesa();
		mesa.setNombre("Aviso " + UUID.randomUUID().toString().substring(0, 8));
		mesas.save(mesa);
		mesasCreadas.add(mesa);
		long id = comandaService.crear(mesa.getId(), mesero.getId(),
				List.of(new ItemSolicitado(cafe.getId(), 1, null))).getId();
		comandasCreadas.add(id);
		mvc.perform(post("/api/comandas/{id}/confirmar", id).header("Authorization", "Bearer " + jwt.generar(mesero)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("ENVIADA"));
		return id;
	}

	/** El cocinero cambia el estado por la API real, igual que su pantalla. */
	private void preparacion(long id, String estado) throws Exception {
		mvc.perform(patch("/api/comandas/{id}/preparacion", id)
				.header("Authorization", "Bearer " + jwt.generar(cocinero))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"estado\":\"" + estado + "\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value(estado));
	}

	/** Lo que consulta el aviso del mesero: las comandas de hoy en LISTA. */
	private List<Map<String, Object>> listas(Usuario quien) throws Exception {
		String json = mvc.perform(get("/api/comandas").param("estado", "LISTA")
				.header("Authorization", "Bearer " + jwt.generar(quien)))
				.andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonPath.read(json, "$[*]");
	}

	private static boolean esDe(Map<String, Object> comanda, long id) {
		return ((Number) comanda.get("id")).longValue() == id;
	}

	/** Espera (hasta el plazo) el cambio de estado de esta comanda hacia {@code estado}. */
	private String esperarEvento(BlockingQueue<String> eventos, long id, String estado) throws InterruptedException {
		Predicate<String> esElQueSeEspera = m -> m.contains("\"tipo\":\"COMANDA_ESTADO_CAMBIADO\"")
				&& m.contains("\"comandaId\":" + id) && m.contains("\"estado\":\"" + estado + "\"");
		long limite = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PLAZO_MS);
		while (System.nanoTime() < limite) {
			String mensaje = eventos.poll(50, TimeUnit.MILLISECONDS);
			if (mensaje != null && esElQueSeEspera.test(mensaje)) {
				return mensaje;
			}
		}
		throw new AssertionError("No llegó al mesero el cambio a " + estado + " de la comanda " + id + " en "
				+ PLAZO_MS + " ms");
	}

	private static long percentil95(List<Long> muestras) {
		List<Long> orden = muestras.stream().sorted().toList();
		int indice = Math.max(1, (int) Math.ceil(0.95 * orden.size())) - 1;
		return orden.get(indice);
	}

	private static long milisDesde(long inicioNanos) {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNanos);
	}

	private Usuario usuario(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Aviso " + rol);
		u.setCorreo("aviso." + rol.name().toLowerCase() + "." + UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("no-se-usa-en-esta-prueba");
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private StompSession conectar(Usuario quien) throws Exception {
		cliente = new WebSocketStompClient(new StandardWebSocketClient());
		cliente.setMessageConverter(new TextoPlano());
		cliente.setTaskScheduler(PLANIFICADOR);
		StompHeaders cabeceras = new StompHeaders();
		cabeceras.add("Authorization", "Bearer " + jwt.generar(quien));
		return cliente.connectAsync("ws://localhost:" + puerto + Destinos.ENDPOINT + "/websocket",
				new WebSocketHttpHeaders(), cabeceras, new StompSessionHandlerAdapter() {
				}).get(5, TimeUnit.SECONDS);
	}

	/** Se suscribe y espera a que el broker registre la suscripción, para no publicar antes de tiempo. */
	private void suscribir(StompSession sesion, String destino, java.util.function.Consumer<String> alRecibir)
			throws InterruptedException {
		int antes = suscripciones(destino);
		sesion.subscribe(destino, new StompFrameHandler() {
			@Override
			public Type getPayloadType(StompHeaders headers) {
				return String.class;
			}

			@Override
			public void handleFrame(StompHeaders headers, Object payload) {
				alRecibir.accept((String) payload);
			}
		});
		long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (suscripciones(destino) <= antes && System.nanoTime() < limite) {
			Thread.sleep(10);
		}
		assertThat(suscripciones(destino)).as("el broker registró la suscripción a " + destino).isGreaterThan(antes);
	}

	private int suscripciones(String destino) {
		SimpMessageHeaderAccessor cabeceras = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
		cabeceras.setDestination(destino);
		Message<byte[]> sonda = MessageBuilder.createMessage(new byte[0], cabeceras.getMessageHeaders());
		return broker.getSubscriptionRegistry().findSubscriptions(sonda).size();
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
