package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.appresso.backend.comandas.Comanda;
import com.appresso.backend.comandas.ComandaRepository;
import com.appresso.backend.comandas.EstadoComanda;
import com.appresso.backend.comandas.EstadoMesa;
import com.appresso.backend.comandas.Mesa;
import com.appresso.backend.comandas.MesaRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:pagos-concurrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class PagosConcurrenciaTest {
	@Autowired PagoService pagos;
	@Autowired JornadaRepository jornadas;
	@Autowired SaldoCajaService saldos;
	@Autowired ComandaRepository comandas;
	@Autowired MesaRepository mesas;
	@Autowired UsuarioRepository usuarios;

	@Test
	void losPrimerosCobrosSimultaneosCompartenJornada() throws Exception {
		Usuario cajero = new Usuario();
		cajero.setNombre("Cajero de prueba");
		cajero.setCorreo(UUID.randomUUID() + "@appresso.test");
		cajero.setContrasenaHash("solo-pruebas");
		cajero.setRol(Rol.CAJERO);
		long actor = usuarios.save(cajero).getId();
		long primera = prepararComanda(cajero, "Mesa 1", "12000");
		long segunda = prepararComanda(cajero, "Mesa 2", "18000");
		assertThat(jornadas.count()).isZero();

		var comienzo = new CyclicBarrier(2);
		try (var hilos = Executors.newFixedThreadPool(2)) {
			var pago1 = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return pagos.registrar(primera, MedioPago.EFECTIVO, UUID.randomUUID(), null, actor).pago();
			});
			var pago2 = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return pagos.registrar(segunda, MedioPago.EFECTIVO, UUID.randomUUID(), null, actor).pago();
			});
			assertThat(pago1.get(15, TimeUnit.SECONDS).jornadaId())
					.isEqualTo(pago2.get(15, TimeUnit.SECONDS).jornadaId());
		}

		assertThat(jornadas.count()).isEqualTo(1L);
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("30000");
	}

	private long prepararComanda(Usuario usuario, String nombreMesa, String valor) {
		Mesa mesa = new Mesa();
		mesa.setNombre(nombreMesa);
		mesa.setEstado(EstadoMesa.OCUPADA);
		Comanda comanda = new Comanda();
		comanda.setMesa(mesas.save(mesa));
		comanda.setMesero(usuario);
		comanda.setEstado(EstadoComanda.LISTA);
		comanda.setSubtotal(new BigDecimal(valor));
		comanda.setTotal(comanda.getSubtotal());
		return comandas.save(comanda).getId();
	}
}
