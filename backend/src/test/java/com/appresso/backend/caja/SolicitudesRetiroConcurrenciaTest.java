package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

/**
 * Solicitudes de retiro atendidas a la vez (6.3.2, SCRUM-170): una decisión duplicada no descuenta dos
 * veces, varias aprobaciones no dejan la caja en negativo y un reenvío no crea dos solicitudes.
 * Sin {@code @Transactional}: cada hilo hace su propio commit, como en el servidor real.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:solicitudes-concurrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class SolicitudesRetiroConcurrenciaTest {

	private static final int INTENTOS = 5;

	@Autowired SolicitudRetiroService servicio;
	@Autowired SolicitudRetiroRepository solicitudes;
	@Autowired SaldoCajaService saldos;
	@Autowired JornadaRepository jornadas;
	@Autowired UsuarioRepository usuarios;

	long admin;
	long cajero;

	@Test
	void laMismaSolicitudDecididaVariasVecesALaVezSoloSeAplicaUnaVez() throws Exception {
		cajaCon("10000");
		Long id = solicitar("1000");

		int aplicadas = aLaVez(i -> decidir(id, i % 2 == 0));

		assertThat(aplicadas).isEqualTo(1);
		SolicitudRetiro resultado = solicitudes.findById(id).orElseThrow();
		assertThat(resultado.resuelta()).isTrue();
		// Si ganó una aprobación se descontó una sola vez; si ganó un rechazo, nada.
		String esperado = resultado.getEstado() == EstadoSolicitudRetiro.APROBADA ? "9000" : "10000";
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo(esperado);
	}

	@Test
	void aprobarVariasALaVezNoDejaLaCajaEnNegativo() throws Exception {
		cajaCon("10000");
		List<Long> ids = new ArrayList<>();
		for (int i = 0; i < INTENTOS; i++) {
			ids.add(solicitar("3000"));
		}

		int aprobadas = aLaVez(i -> {
			try {
				servicio.decidir(ids.get(i), EstadoSolicitudRetiro.APROBADA, admin);
				return true;
			}
			catch (SaldoInsuficienteException e) {
				return false;
			}
		});

		assertThat(aprobadas).isEqualTo(3);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("1000");
		// Las que no alcanzaron siguen pendientes, para aprobarlas cuando haya efectivo o rechazarlas.
		assertThat(ids.stream().map(id -> solicitudes.findById(id).orElseThrow().getEstado()))
				.containsOnly(EstadoSolicitudRetiro.APROBADA, EstadoSolicitudRetiro.PENDIENTE)
				.filteredOn(e -> e == EstadoSolicitudRetiro.PENDIENTE).hasSize(2);
	}

	@Test
	void reenviosSimultaneosDeLaMismaSolicitudCreanUnaSola() throws Exception {
		cajaCon("10000");
		UUID operacion = UUID.randomUUID();
		long antes = solicitudes.count();

		int nuevas = aLaVez(i -> !servicio.solicitar(new BigDecimal("2000"), "Hielo", operacion, cajero).repetida());

		assertThat(nuevas).isEqualTo(1);
		assertThat(solicitudes.count()).isEqualTo(antes + 1);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
	}

	private boolean decidir(Long id, boolean aprobar) {
		try {
			servicio.decidir(id, aprobar ? EstadoSolicitudRetiro.APROBADA : EstadoSolicitudRetiro.RECHAZADA, admin);
			return true;
		}
		catch (SolicitudResueltaException e) {
			return false;
		}
	}

	private Long solicitar(String valor) {
		return servicio.solicitar(new BigDecimal(valor), "Retiro de prueba", UUID.randomUUID(), cajero).solicitud().id();
	}

	/** Abre una jornada nueva (la más reciente es la actual) con un administrador y un cajero. */
	private void cajaCon(String efectivo) {
		Usuario a = cuenta(Rol.ADMINISTRADOR);
		admin = a.getId();
		cajero = cuenta(Rol.CAJERO).getId();
		Jornada jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal(efectivo));
		jornada.setAbiertaPor(a);
		jornadas.save(jornada);
	}

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Concurrencia " + rol);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		return usuarios.save(u);
	}

	interface Operacion {
		boolean ejecutar(int hilo) throws Exception;
	}

	/** Ejecuta la operación en varios hilos a la vez y cuenta cuántos devolvieron true. */
	private int aLaVez(Operacion operacion) throws Exception {
		var comienzo = new CyclicBarrier(INTENTOS);
		var numero = new AtomicInteger();
		int aciertos = 0;
		try (var hilos = Executors.newFixedThreadPool(INTENTOS)) {
			List<Future<Boolean>> resultados = new ArrayList<>();
			for (int i = 0; i < INTENTOS; i++) {
				Callable<Boolean> tarea = () -> {
					int hilo = numero.getAndIncrement();
					comienzo.await(10, TimeUnit.SECONDS);
					return operacion.ejecutar(hilo);
				};
				resultados.add(hilos.submit(tarea));
			}
			for (Future<Boolean> r : resultados) {
				if (r.get(15, TimeUnit.SECONDS)) {
					aciertos++;
				}
			}
		}
		return aciertos;
	}

}
