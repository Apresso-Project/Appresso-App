package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:qr-concurrencia;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class QrConfiguracionConcurrenciaTest {

	@Autowired QrPagoService servicio;
	@Autowired ConfiguracionEstablecimientoRepository configuraciones;
	@Autowired UsuarioRepository usuarios;
	@Autowired RegistroAuditoriaRepository auditoria;

	@Test
	void dosPrimerasConfiguracionesActualizanLaMismaFila() throws Exception {
		long admin = prepararAdministrador();
		String primeraUrl = "https://caffebar.example/primer-qr.png";
		String segundaUrl = "https://caffebar.example/segundo-qr.png";
		assertThat(configuraciones.count()).isZero();

		var comienzo = new CyclicBarrier(2);
		try (var hilos = Executors.newFixedThreadPool(2)) {
			var primera = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return servicio.configurar("CaffeBar", primeraUrl, admin);
			});
			var segunda = hilos.submit(() -> {
				comienzo.await(10, TimeUnit.SECONDS);
				return servicio.configurar("CaffeBar", segundaUrl, admin);
			});
			assertThat(primera.get(15, TimeUnit.SECONDS).qrPagoUrl()).isEqualTo(primeraUrl);
			assertThat(segunda.get(15, TimeUnit.SECONDS).qrPagoUrl()).isEqualTo(segundaUrl);
		}

		var guardada = configuraciones.findAll();
		assertThat(guardada).hasSize(1);
		assertThat(servicio.consultar().qrPagoUrl()).isIn(primeraUrl, segundaUrl)
				.isEqualTo(guardada.getFirst().getQrPagoUrl());
		assertThat(auditoria.findAll())
				.filteredOn(r -> r.getTipoOperacion().equals("QR_PAGO_CONFIGURADO"))
				.extracting(RegistroAuditoria::getEntidadId)
				.containsExactly(guardada.getFirst().getId(), guardada.getFirst().getId());
	}

	private long prepararAdministrador() {
		Usuario admin = new Usuario();
		admin.setNombre("Administrador de prueba");
		admin.setCorreo(UUID.randomUUID() + "@appresso.test");
		admin.setContrasenaHash("solo-pruebas");
		admin.setRol(Rol.ADMINISTRADOR);
		return usuarios.save(admin).getId();
	}
}
