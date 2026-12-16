package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.auth.JwtService;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

/**
 * Aprobación y rechazo de solicitudes de retiro (6.3.2, RF-36, SCRUM-164) con la cadena de seguridad
 * real. La caja parte de 10000 en efectivo.
 */
@SpringBootTest
@Transactional
class DecisionSolicitudRetiroTest {

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired SolicitudRetiroRepository solicitudes;
	@Autowired SolicitudRetiroService servicio;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired SaldoCajaService saldos;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	Jornada jornada;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		cajero = cuenta(Rol.CAJERO);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);
	}

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash("solo-pruebas");
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private SolicitudRetiro pendiente(String valor) {
		Long id = servicio.solicitar(new BigDecimal(valor), "Compra de hielo", UUID.randomUUID(), cajero.getId())
				.solicitud().id();
		return solicitudes.findById(id).orElseThrow();
	}

	private ResultActions decidir(Long id, String decision, Usuario quien) throws Exception {
		return mvc.perform(patch("/api/solicitudes-retiro/" + id + "/decision")
				.header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"" + decision + "\"}"));
	}

	@Test
	void aprobarDescuentaElEfectivoYDejaAlCajeroYAlAdministradorEnElLibro() throws Exception {
		SolicitudRetiro solicitud = pendiente("4000.50");
		BigDecimal transferencias = saldos.saldos().transferencias();
		Instant antes = Instant.now().minusSeconds(5);

		decidir(solicitud.getId(), "APROBADA", admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("APROBADA"))
				.andExpect(jsonPath("$.resueltaPorId").value(admin.getId()))
				.andExpect(jsonPath("$.resueltaPorNombre").value(admin.getNombre()))
				.andExpect(jsonPath("$.fechaResolucion").exists());

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("5999.50");
		assertThat(saldos.saldos().transferencias()).isEqualByComparingTo(transferencias);

		MovimientoCaja retiro = movimientos.findAll().stream()
				.filter(m -> m.getSolicitudRetiro() != null && m.getSolicitudRetiro().getId().equals(solicitud.getId()))
				.findFirst().orElseThrow();
		assertThat(retiro.getTipo()).isEqualTo(TipoMovimientoCaja.RETIRO);
		assertThat(retiro.getMedio()).isEqualTo(MedioPago.EFECTIVO);
		assertThat(retiro.getValor()).isEqualByComparingTo("4000.50");
		assertThat(retiro.getConcepto()).isEqualTo("Compra de hielo");
		assertThat(retiro.getRegistradoPor().getId()).isEqualTo(cajero.getId());
		assertThat(retiro.getAutorizadoPor().getId()).isEqualTo(admin.getId());
		assertThat(retiro.getJornada().getId()).isEqualTo(jornada.getId());
		assertThat(retiro.getFecha()).isBetween(antes, Instant.now().plusSeconds(5));

		SolicitudRetiro guardada = solicitudes.findById(solicitud.getId()).orElseThrow();
		assertThat(guardada.getEstado()).isEqualTo(EstadoSolicitudRetiro.APROBADA);
		assertThat(guardada.getResueltaPor().getId()).isEqualTo(admin.getId());
		assertThat(guardada.getFechaResolucion()).isBetween(antes, Instant.now().plusSeconds(5));
		assertThat(auditoria.findByEntidadAndEntidadIdOrderByFechaAscIdAsc("SolicitudRetiro", solicitud.getId()))
				.extracting(r -> r.getTipoOperacion())
				.containsExactly("SOLICITUD_RETIRO_REGISTRADA", "SOLICITUD_RETIRO_APROBADA");
	}

	@Test
	void rechazarNoTocaElSaldoNiElLibro() throws Exception {
		SolicitudRetiro solicitud = pendiente("3000");
		long movimientosAntes = movimientos.count();

		decidir(solicitud.getId(), "RECHAZADA", admin).andExpect(status().isOk())
				.andExpect(jsonPath("$.estado").value("RECHAZADA"))
				.andExpect(jsonPath("$.resueltaPorId").value(admin.getId()));

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
		assertThat(movimientos.count()).isEqualTo(movimientosAntes);
		SolicitudRetiro guardada = solicitudes.findById(solicitud.getId()).orElseThrow();
		assertThat(guardada.getEstado()).isEqualTo(EstadoSolicitudRetiro.RECHAZADA);
		assertThat(guardada.getResueltaPor().getId()).isEqualTo(admin.getId());
		assertThat(guardada.getFechaResolucion()).isNotNull();
	}

	@Test
	void unaSolicitudResueltaNoSePuedeCambiar() throws Exception {
		SolicitudRetiro aprobada = pendiente("1000");
		decidir(aprobada.getId(), "APROBADA", admin).andExpect(status().isOk());

		decidir(aprobada.getId(), "RECHAZADA", admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Esta solicitud ya fue aprobada y no se puede cambiar."));
		decidir(aprobada.getId(), "APROBADA", admin).andExpect(status().isConflict());

		SolicitudRetiro rechazada = pendiente("1000");
		decidir(rechazada.getId(), "RECHAZADA", admin).andExpect(status().isOk());
		decidir(rechazada.getId(), "APROBADA", admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Esta solicitud ya fue rechazada y no se puede cambiar."));

		// Solo se descontó la primera aprobación.
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("9000");
		assertThat(solicitudes.findById(rechazada.getId()).orElseThrow().getEstado())
				.isEqualTo(EstadoSolicitudRetiro.RECHAZADA);
	}

	@Test
	void siElEfectivoNoAlcanzaNoSeApruebaYSiguePendiente() throws Exception {
		SolicitudRetiro solicitud = pendiente("10000.01");

		decidir(solicitud.getId(), "APROBADA", admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("El retiro supera el efectivo disponible en caja."));

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
		assertThat(solicitudes.findById(solicitud.getId()).orElseThrow().getEstado())
				.isEqualTo(EstadoSolicitudRetiro.PENDIENTE);

		// Se puede retirar exactamente todo el saldo.
		decidir(pendiente("10000").getId(), "APROBADA", admin).andExpect(status().isOk());
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("0");
	}

	@Test
	void laDecisionEsObligatoriaYNoPuedeSerPendiente() throws Exception {
		SolicitudRetiro solicitud = pendiente("1000");
		decidir(solicitud.getId(), "PENDIENTE", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.decision").value("La decisión debe ser APROBADA o RECHAZADA"));
		mvc.perform(patch("/api/solicitudes-retiro/" + solicitud.getId() + "/decision")
				.header("Authorization", "Bearer " + jwt.generar(admin))
				.contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.decision").value("Indica si apruebas o rechazas la solicitud"));
		decidir(solicitud.getId(), "OTRA", admin).andExpect(status().isBadRequest());

		assertThat(solicitudes.findById(solicitud.getId()).orElseThrow().getEstado())
				.isEqualTo(EstadoSolicitudRetiro.PENDIENTE);
	}

	@Test
	void unaSolicitudQueNoExisteResponde404() throws Exception {
		decidir(999_999L, "APROBADA", admin).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.mensaje").value("La solicitud de retiro no existe."));
	}

	@ParameterizedTest
	@EnumSource(value = Rol.class, names = "ADMINISTRADOR", mode = EnumSource.Mode.EXCLUDE)
	void soloElAdministradorDecide(Rol rol) throws Exception {
		SolicitudRetiro solicitud = pendiente("1000");
		Usuario otro = cuenta(rol);

		decidir(solicitud.getId(), "APROBADA", otro).andExpect(status().isForbidden());
		assertThatThrownBy(() -> servicio.decidir(solicitud.getId(), EstadoSolicitudRetiro.APROBADA, otro.getId()))
				.isInstanceOf(AccessDeniedException.class);

		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("10000");
		assertThat(solicitudes.findById(solicitud.getId()).orElseThrow().getEstado())
				.isEqualTo(EstadoSolicitudRetiro.PENDIENTE);
	}

}
