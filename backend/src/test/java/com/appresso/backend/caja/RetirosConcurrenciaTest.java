package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:retiros-concurrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class RetirosConcurrenciaTest {

	private static final int INTENTOS = 5;

	@Autowired MovimientoCajaService servicio;
	@Autowired SaldoCajaService saldos;
	@Autowired JornadaRepository jornadas;
	@Autowired UsuarioRepository usuarios;

	@Test
	void retirosSimultaneosNoDejanLaCajaEnNegativo() throws Exception {
		long actor = cajaCon("10000");

		int aceptados = aLaVez(() -> {
			try {
				servicio.registrarRetiro(new BigDecimal("7000"), "Retiro simultáneo", UUID.randomUUID(), actor);
				return true;
			}
			catch (SaldoInsuficienteException e) {
				return false;
			}
		});

		assertThat(aceptados).isEqualTo(1);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("3000");
	}

	@Test
	void reenviosSimultaneosDelMismoMovimientoCuentanUnaSolaVez() throws Exception {
		long actor = cajaCon("10000");
		UUID ingreso = UUID.randomUUID();
		UUID retiro = UUID.randomUUID();
		Instant fecha = Instant.now();

		int ingresos = aLaVez(() -> !servicio.registrarIngreso(new BigDecimal("5000"), fecha, "Base", ingreso, actor)
				.repetido());
		int retiros = aLaVez(() -> !servicio.registrarRetiro(new BigDecimal("2000"), "Proveedor", retiro, actor)
				.repetido());

		assertThat(ingresos).isEqualTo(1);
		assertThat(retiros).isEqualTo(1);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("13000");
	}

	/** Abre una jornada nueva (la más reciente es la actual) y devuelve el administrador que la abrió. */
	private long cajaCon(String efectivo) {
		Usuario admin = new Usuario();
		admin.setNombre("Administrador de prueba");
		admin.setCorreo(UUID.randomUUID() + "@appresso.test");
		admin.setContrasenaHash("solo-pruebas");
		admin.setRol(Rol.ADMINISTRADOR);
		long actor = usuarios.save(admin).getId();
		Jornada jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal(efectivo));
		jornada.setAbiertaPor(admin);
		jornadas.save(jornada);
		return actor;
	}

	/** Ejecuta la operación en varios hilos a la vez y cuenta cuántos devolvieron true. */
	private int aLaVez(Callable<Boolean> operacion) throws Exception {
		var comienzo = new CyclicBarrier(INTENTOS);
		int aciertos = 0;
		try (var hilos = Executors.newFixedThreadPool(INTENTOS)) {
			List<Future<Boolean>> resultados = new ArrayList<>();
			for (int i = 0; i < INTENTOS; i++) {
				resultados.add(hilos.submit(() -> {
					comienzo.await(10, TimeUnit.SECONDS);
					return operacion.call();
				}));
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
