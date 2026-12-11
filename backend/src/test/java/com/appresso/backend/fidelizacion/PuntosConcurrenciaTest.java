package com.appresso.backend.fidelizacion;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.appresso.backend.caja.ConflictoPagoException;
import com.appresso.backend.caja.MedioPago;
import com.appresso.backend.caja.PagoService;
import com.appresso.backend.comandas.Comanda;
import com.appresso.backend.comandas.ComandaRepository;
import com.appresso.backend.comandas.EstadoComanda;
import com.appresso.backend.comandas.EstadoMesa;
import com.appresso.backend.comandas.Mesa;
import com.appresso.backend.comandas.MesaRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

/**
 * SCRUM-161 (HU 7.2.1): pagos simultáneos de verdad, cada uno en su hilo y su transacción. Base
 * propia para no cruzarse con otras pruebas.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:puntos-concurrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class PuntosConcurrenciaTest {

	@Autowired PagoService pagos;
	@Autowired ClienteRepository clientes;
	@Autowired ComandaRepository comandas;
	@Autowired MesaRepository mesas;
	@Autowired UsuarioRepository usuarios;

	@Test
	void dosComandasDelMismoClientePagadasALaVezSumanDosPuntos() throws Exception {
		Usuario cajero = cajero();
		Cliente cliente = cliente();
		long primera = comanda(cajero, cliente);
		long segunda = comanda(cajero, cliente);

		List<Object> resultados = aLaVez(
				() -> pagos.registrar(primera, MedioPago.EFECTIVO, UUID.randomUUID(), null, cajero.getId()),
				() -> pagos.registrar(segunda, MedioPago.TRANSFERENCIA, UUID.randomUUID(), null, cajero.getId()));

		assertThat(resultados).allMatch(r -> r instanceof PagoService.Resultado);
		assertThat(clientes.findById(cliente.getId()).orElseThrow().getPuntos()).isEqualTo(2);
	}

	@Test
	void laMismaComandaCobradaDosVecesALaVezSumaUnSoloPunto() throws Exception {
		Usuario cajero = cajero();
		Cliente cliente = cliente();
		long comanda = comanda(cajero, cliente);

		List<Object> resultados = aLaVez(
				() -> pagos.registrar(comanda, MedioPago.EFECTIVO, UUID.randomUUID(), null, cajero.getId()),
				() -> pagos.registrar(comanda, MedioPago.EFECTIVO, UUID.randomUUID(), null, cajero.getId()));

		assertThat(resultados).filteredOn(r -> r instanceof PagoService.Resultado).hasSize(1);
		assertThat(resultados).filteredOn(r -> r instanceof ConflictoPagoException).hasSize(1);
		assertThat(clientes.findById(cliente.getId()).orElseThrow().getPuntos()).isEqualTo(1);
	}

	@Test
	void reintentosSimultaneosDelMismoPagoSumanUnSoloPunto() throws Exception {
		Usuario cajero = cajero();
		Cliente cliente = cliente();
		long comanda = comanda(cajero, cliente);
		UUID mismo = UUID.randomUUID();

		List<Object> resultados = aLaVez(
				() -> pagos.registrar(comanda, MedioPago.EFECTIVO, mismo, null, cajero.getId()),
				() -> pagos.registrar(comanda, MedioPago.EFECTIVO, mismo, null, cajero.getId()));

		// Uno registra y el otro, según quién llegue segundo, ve el pago (repetido) o choca (409).
		assertThat(resultados).filteredOn(r -> r instanceof PagoService.Resultado res && !res.repetido()).hasSize(1);
		assertThat(clientes.findById(cliente.getId()).orElseThrow().getPuntos()).isEqualTo(1);
	}

	// ------------------------------------------------------------------ apoyo

	/** Ejecuta las dos tareas a la vez; cada resultado es lo que devolvió o la excepción que lanzó. */
	@SafeVarargs
	private static List<Object> aLaVez(Callable<Object>... tareas) throws Exception {
		var comienzo = new CyclicBarrier(tareas.length);
		List<Object> resultados = new ArrayList<>();
		try (var hilos = Executors.newFixedThreadPool(tareas.length)) {
			List<Future<Object>> futuros = new ArrayList<>();
			for (Callable<Object> tarea : tareas) {
				futuros.add(hilos.submit(() -> {
					comienzo.await(10, TimeUnit.SECONDS);
					return tarea.call();
				}));
			}
			for (Future<Object> f : futuros) {
				try {
					resultados.add(f.get(20, TimeUnit.SECONDS));
				}
				catch (ExecutionException e) {
					resultados.add(e.getCause());
				}
			}
		}
		return resultados;
	}

	private Usuario cajero() {
		Usuario u = new Usuario();
		u.setNombre("Cajero de prueba");
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(Rol.CAJERO);
		return usuarios.save(u);
	}

	private Cliente cliente() {
		Cliente c = new Cliente();
		c.setNombre("Luis");
		c.setApellido("Gómez");
		c.setDocumento(String.valueOf(1_000_000_000L + (long) (Math.random() * 8_999_999_999L)));
		c.setCelular("3007654321");
		c.setAceptoTratamientoDatos(true);
		c.setFechaAceptacionDatos(Instant.now());
		return clientes.save(c);
	}

	private long comanda(Usuario usuario, Cliente cliente) {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		Comanda comanda = new Comanda();
		comanda.setMesa(mesas.save(mesa));
		comanda.setMesero(usuario);
		comanda.setEstado(EstadoComanda.LISTA);
		comanda.setSubtotal(new BigDecimal("9000"));
		comanda.setTotal(comanda.getSubtotal());
		comanda.setCliente(cliente);
		return comandas.save(comanda).getId();
	}

}
