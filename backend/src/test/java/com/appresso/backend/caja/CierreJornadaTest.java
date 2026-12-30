package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
import com.jayway.jsonpath.JsonPath;

/**
 * Cierre de jornada (6.5.1, SCRUM-180) con la cadena de seguridad real.
 *
 * <p>La jornada abierta parte de 10000 en efectivo y tiene: un pago en efectivo de 5000, un ingreso
 * de 2000, un retiro de 3000 y un pago por transferencia de 4000. Efectivo disponible: 14000.</p>
 */
@SpringBootTest
@Transactional
class CierreJornadaTest {

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired InformeCierreRepository informes;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired SaldoCajaService saldos;
	@Autowired MovimientoCajaService movimientosManuales;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	Jornada jornada;
	/** Neto de transferencias de jornadas anteriores (las que dejen las migraciones o los datos de prueba). */
	BigDecimal transferenciasPrevias;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		admin = cuenta(Rol.ADMINISTRADOR);
		cajero = cuenta(Rol.CAJERO);
		jornadas.findAll().forEach(j -> j.setEstado(EstadoJornada.CERRADA));
		transferenciasPrevias = saldos.saldos().transferencias();
		jornada = new Jornada();
		jornada.setSaldoInicialEfectivo(new BigDecimal("10000.00"));
		jornada.setAbiertaPor(admin);
		jornadas.saveAndFlush(jornada);

		movimiento(TipoMovimientoCaja.PAGO, MedioPago.EFECTIVO, "5000");
		movimiento(TipoMovimientoCaja.INGRESO, MedioPago.EFECTIVO, "2000");
		movimiento(TipoMovimientoCaja.RETIRO, MedioPago.EFECTIVO, "3000");
		movimiento(TipoMovimientoCaja.PAGO, MedioPago.TRANSFERENCIA, "4000");
		movimientos.flush();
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

	private void movimiento(TipoMovimientoCaja tipo, MedioPago medio, String valor) {
		MovimientoCaja m = new MovimientoCaja();
		m.setJornada(jornada);
		m.setTipo(tipo);
		m.setMedio(medio);
		m.setValor(new BigDecimal(valor));
		m.setConcepto("Prueba " + tipo);
		m.setFecha(Instant.now());
		m.setRegistradoPor(admin);
		movimientos.save(m);
	}

	private String cuerpo(String base, String retiro) {
		return cuerpo(jornada.getId(), base, retiro);
	}

	private static String cuerpo(Long jornadaId, String base, String retiro) {
		String conRetiro = retiro == null ? "" : ",\"retiroExcedente\":\"" + retiro + "\"";
		return "{\"jornadaId\":%d,\"baseSiguienteJornada\":\"%s\"%s}".formatted(jornadaId, base, conRetiro);
	}

	private ResultActions cerrar(String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(post("/api/jornadas/cierre").header("Authorization", "Bearer " + jwt.generar(quien))
				.contentType(MediaType.APPLICATION_JSON).content(cuerpo));
	}

	private ResultActions resumen(Usuario quien) throws Exception {
		return mvc.perform(get("/api/jornadas/actual").header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	private static void dinero(String json, String ruta, String esperado) {
		Object valor = JsonPath.read(json, ruta);
		assertThat(new BigDecimal(valor.toString())).as(ruta).isEqualByComparingTo(esperado);
	}

	/** Sigue abierta y sin informe ni movimientos nuevos: lo rechazado no deja rastro. */
	private void sinCambios(long movimientosAntes) {
		assertThat(jornadas.findById(jornada.getId()).orElseThrow().getEstado()).isEqualTo(EstadoJornada.ABIERTA);
		assertThat(informes.findByJornadaId(jornada.getId())).isEmpty();
		assertThat(movimientos.count()).isEqualTo(movimientosAntes);
	}

	// ---------------------------------------------------------------- totales (SCRUM-176)

	@Test
	void elResumenSeparaEfectivoYTransferencias() throws Exception {
		String json = resumen(cajero).andExpect(status().isOk())
				.andExpect(jsonPath("$.jornadaId").value(jornada.getId()))
				.andExpect(jsonPath("$.abiertaPorNombre").value(admin.getNombre()))
				.andExpect(jsonPath("$.fechaApertura").exists())
				.andExpect(jsonPath("$.calculadoEn").exists())
				.andReturn().getResponse().getContentAsString();

		dinero(json, "$.efectivo.saldoInicial", "10000");
		dinero(json, "$.efectivo.ingresos", "7000");
		dinero(json, "$.efectivo.egresos", "3000");
		dinero(json, "$.efectivo.saldoFinal", "14000");
		dinero(json, "$.efectivoDisponible", "14000");
		dinero(json, "$.transferencias.saldoInicial", transferenciasPrevias.toPlainString());
		dinero(json, "$.transferencias.ingresos", "4000");
		dinero(json, "$.transferencias.egresos", "0");
		dinero(json, "$.transferencias.saldoFinal", transferenciasPrevias.add(new BigDecimal("4000")).toPlainString());
	}

	@Test
	void sinJornadaAbiertaElResumenResponde404() throws Exception {
		jornada.setEstado(EstadoJornada.CERRADA);
		jornadas.flush();

		resumen(admin).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.mensaje").value(CierreJornadaException.SIN_JORNADA_ABIERTA));
	}

	// ---------------------------------------------------------------- cierre (SCRUM-177)

	@Test
	void elCajeroCierraConBaseYQuedanFechaUsuarioEInforme() throws Exception {
		Instant antes = Instant.now().minusSeconds(5);

		String json = cerrar(cuerpo("4000", null), cajero).andExpect(status().isOk())
				.andExpect(jsonPath("$.jornadaId").value(jornada.getId()))
				.andExpect(jsonPath("$.cerradaPorId").value(cajero.getId()))
				.andExpect(jsonPath("$.cerradaPorNombre").value(cajero.getNombre()))
				.andExpect(jsonPath("$.fechaCierre").exists())
				.andReturn().getResponse().getContentAsString();

		dinero(json, "$.efectivo.saldoFinal", "14000");
		dinero(json, "$.efectivoDisponible", "14000");
		dinero(json, "$.baseSiguienteJornada", "4000");
		dinero(json, "$.retiroExcedente", "0");
		dinero(json, "$.excedenteEnCaja", "10000");

		Jornada cerrada = jornadas.findById(jornada.getId()).orElseThrow();
		assertThat(cerrada.getEstado()).isEqualTo(EstadoJornada.CERRADA);
		assertThat(cerrada.getFechaCierre()).isBetween(antes, Instant.now().plusSeconds(5));
		assertThat(cerrada.getCerradaPor().getId()).isEqualTo(cajero.getId());
		assertThat(cerrada.getBaseSiguienteJornada()).isEqualByComparingTo("4000");
		assertThat(cerrada.getRetiroExcedente()).isEqualByComparingTo("0");

		InformeCierre informe = informes.findByJornadaId(jornada.getId()).orElseThrow();
		assertThat(informe.getSaldoInicialEfectivo()).isEqualByComparingTo("10000");
		assertThat(informe.getIngresosEfectivo()).isEqualByComparingTo("7000");
		assertThat(informe.getEgresosEfectivo()).isEqualByComparingTo("3000");
		assertThat(informe.getSaldoFinalEfectivo()).isEqualByComparingTo("14000");
		assertThat(informe.getBaseReservada()).isEqualByComparingTo("4000");
		assertThat(informe.getIngresosTransferencias()).isEqualByComparingTo("4000");
		assertThat(informe.getSaldoFinalTransferencias())
				.isEqualByComparingTo(transferenciasPrevias.add(new BigDecimal("4000")));

		assertThat(auditoria.findByEntidadAndEntidadIdOrderByFechaAscIdAsc("Jornada", jornada.getId()))
				.anySatisfy(r -> {
					assertThat(r.getTipoOperacion()).isEqualTo("JORNADA_CERRADA");
					assertThat(r.getUsuario().getId()).isEqualTo(cajero.getId());
				});
	}

	@Test
	void losTotalesDelInformeCoincidenConLaSumaDeLosMovimientosDelDia() throws Exception {
		cerrar(cuerpo("4000", "6000"), admin).andExpect(status().isOk());

		List<MovimientoCaja> delDia = movimientos.findAll().stream()
				.filter(m -> m.getJornada().getId().equals(jornada.getId())).toList();
		InformeCierre informe = informes.findByJornadaId(jornada.getId()).orElseThrow();

		assertThat(informe.getIngresosEfectivo()).isEqualByComparingTo(suma(delDia, MedioPago.EFECTIVO, false));
		assertThat(informe.getEgresosEfectivo()).isEqualByComparingTo(suma(delDia, MedioPago.EFECTIVO, true));
		assertThat(informe.getIngresosTransferencias()).isEqualByComparingTo(suma(delDia, MedioPago.TRANSFERENCIA, false));
		assertThat(informe.getEgresosTransferencias()).isEqualByComparingTo(suma(delDia, MedioPago.TRANSFERENCIA, true));
		assertThat(informe.getSaldoFinalEfectivo()).isEqualByComparingTo(informe.getSaldoInicialEfectivo()
				.add(informe.getIngresosEfectivo()).subtract(informe.getEgresosEfectivo()));
	}

	@Test
	void elInformeCumpleLaFormulaEnLosDosMediosYConservaQuienCerro() throws Exception {
		String nombre = cajero.getNombre();
		cerrar(cuerpo("4000", null), cajero).andExpect(status().isOk());

		cajero.setNombre("Nombre cambiado");
		usuarios.saveAndFlush(cajero);

		InformeCierre i = informes.findByJornadaId(jornada.getId()).orElseThrow();
		assertThat(i.getCerradaPorNombre()).isEqualTo(nombre);
		assertThat(i.getSaldoFinalEfectivo()).isEqualByComparingTo(
				i.getSaldoInicialEfectivo().add(i.getIngresosEfectivo()).subtract(i.getEgresosEfectivo()));
		assertThat(i.getSaldoFinalTransferencias()).isEqualByComparingTo(i.getSaldoInicialTransferencias()
				.add(i.getIngresosTransferencias()).subtract(i.getEgresosTransferencias()));
	}

	private static BigDecimal suma(List<MovimientoCaja> lista, MedioPago medio, boolean retiros) {
		return lista.stream()
				.filter(m -> m.getMedio() == medio && (m.getTipo() == TipoMovimientoCaja.RETIRO) == retiros)
				.map(MovimientoCaja::getValor).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	@Test
	void elAdministradorRetiraElExcedenteYQuedaEnElLibro() throws Exception {
		String json = cerrar(cuerpo("4000", "10000"), admin).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		dinero(json, "$.efectivoDisponible", "14000");
		dinero(json, "$.efectivo.egresos", "13000");
		dinero(json, "$.efectivo.saldoFinal", "4000");
		dinero(json, "$.retiroExcedente", "10000");
		dinero(json, "$.excedenteEnCaja", "0");

		MovimientoCaja retiro = movimientos.findAll().stream()
				.filter(m -> CierreJornadaService.CONCEPTO_RETIRO.equals(m.getConcepto())).findFirst().orElseThrow();
		assertThat(retiro.getJornada().getId()).isEqualTo(jornada.getId());
		assertThat(retiro.getTipo()).isEqualTo(TipoMovimientoCaja.RETIRO);
		assertThat(retiro.getMedio()).isEqualTo(MedioPago.EFECTIVO);
		assertThat(retiro.getValor()).isEqualByComparingTo("10000");
		assertThat(retiro.getAutorizadoPor().getId()).isEqualTo(admin.getId());

		// La caja queda con la base: es el efectivo con el que parte la siguiente jornada.
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("4000");
	}

	@Test
	void unMovimientoSinJornadaAbreUnaProvisionalConLaBase() throws Exception {
		cerrar(cuerpo("4000", null), cajero).andExpect(status().isOk());

		movimientosManuales.registrarIngreso(new BigDecimal("1000"), Instant.now(), "Cambio", UUID.randomUUID(),
				admin.getId());

		var actual = saldos.saldos();
		assertThat(actual.jornadaId()).isNotEqualTo(jornada.getId());
		assertThat(actual.efectivo()).isEqualByComparingTo("15000");
		assertThat(jornadas.findById(actual.jornadaId()).orElseThrow().getSaldoInicialEfectivo())
				.isEqualByComparingTo("4000");
		abrir(admin).andExpect(status().isConflict());
	}

	@Test
	void unaBaseDeCeroSePermite() throws Exception {
		cerrar(cuerpo("0", null), cajero).andExpect(status().isOk());
		assertThat(informes.findByJornadaId(jornada.getId())).isPresent();
	}

	// ---------------------------------------------------------------- efectivo disponible (SCRUM-178)

	@Test
	void laBaseMasElRetiroNoPuedenSuperarElEfectivoDisponible() throws Exception {
		long antes = movimientos.count();

		cerrar(cuerpo("4000", "10000.01"), admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(CierreJornadaException.EFECTIVO_INSUFICIENTE))
				.andExpect(jsonPath("$.campos.baseSiguienteJornada").value(CierreJornadaException.EFECTIVO_INSUFICIENTE))
				.andExpect(jsonPath("$.campos.retiroExcedente").value(CierreJornadaException.EFECTIVO_INSUFICIENTE));
		sinCambios(antes);

		cerrar(cuerpo("14000.01", null), cajero).andExpect(status().isConflict())
				.andExpect(jsonPath("$.campos.baseSiguienteJornada").exists())
				.andExpect(jsonPath("$.campos.retiroExcedente").doesNotExist());
		sinCambios(antes);
	}

	// ---------------------------------------------------------------- retiro solo del administrador (SCRUM-179)

	@Test
	void elCajeroNoRetiraAlCerrarYSeLeIndicaLaSolicitud() throws Exception {
		long antes = movimientos.count();

		cerrar(cuerpo("4000", "1000"), cajero).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.mensaje").value(CierreJornadaException.RETIRO_SOLO_ADMINISTRADOR))
				.andExpect(jsonPath("$.campos.retiroExcedente").exists());

		sinCambios(antes);
	}

	@Test
	void unRetiroDeCeroDelCajeroEsIgualQueNoEnviarlo() throws Exception {
		cerrar(cuerpo("4000", "0"), cajero).andExpect(status().isOk());
	}

	// ---------------------------------------------------------------- duplicados y permisos (SCRUM-180)

	@Test
	void unSegundoCierreDeLaMismaJornadaSeRechaza() throws Exception {
		cerrar(cuerpo("4000", "10000"), admin).andExpect(status().isOk());
		long movimientosTrasCierre = movimientos.count();

		cerrar(cuerpo("4000", "10000"), admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(CierreJornadaException.YA_CERRADA));
		cerrar(cuerpo("0", null), cajero).andExpect(status().isConflict());

		assertThat(movimientos.count()).isEqualTo(movimientosTrasCierre);
		assertThat(informes.findAll().stream().filter(i -> i.getJornada().getId().equals(jornada.getId())))
				.hasSize(1);
	}

	@Test
	void unaJornadaQueNoExisteResponde404() throws Exception {
		cerrar(cuerpo(999_999L, "0", null), admin).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.mensaje").value("Jornada 999999 no existe"));
	}

	@Test
	void losCamposFaltantesOFueraDeLimiteSeRechazan() throws Exception {
		long antes = movimientos.count();
		cerrar("{}", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("Revisa los datos ingresados."))
				.andExpect(jsonPath("$.campos.jornadaId").value("Falta la jornada que se va a cerrar"))
				.andExpect(jsonPath("$.campos.baseSiguienteJornada").value("Ingresa la base para la siguiente jornada"));
		cerrar(cuerpo("-1", null), admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.baseSiguienteJornada").value("La base no puede ser negativa"));
		cerrar(cuerpo("10.001", "-5"), admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.baseSiguienteJornada")
						.value("La base admite hasta 12 enteros y 2 decimales"))
				.andExpect(jsonPath("$.campos.retiroExcedente").value("El retiro no puede ser negativo"));
		cerrar("{\"jornadaId\":", admin).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.mensaje").value("La solicitud no tiene un formato válido."));
		sinCambios(antes);
	}

	@ParameterizedTest
	@EnumSource(value = Rol.class, names = { "MESERO", "COCINERO", "CLIENTE" })
	void losDemasRolesNoVenNiCierran(Rol rol) throws Exception {
		Usuario otro = cuenta(rol);
		long antes = movimientos.count();

		resumen(otro).andExpect(status().isForbidden());
		cerrar(cuerpo("0", null), otro).andExpect(status().isForbidden());

		sinCambios(antes);
	}

	@Test
	void sinSesionResponde401() throws Exception {
		mvc.perform(get("/api/jornadas/actual")).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/jornadas/cierre").contentType(MediaType.APPLICATION_JSON).content(cuerpo("0", null)))
				.andExpect(status().isUnauthorized());
	}

	@Test
	void elInformeConsultadoDespuesNoCambiaAunqueHayaMovimientosNuevos() throws Exception {
		cerrar(cuerpo("4000", null), cajero).andExpect(status().isOk());
		String antes = informe(jornada.getId(), admin).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();

		movimientosManuales.registrarIngreso(new BigDecimal("999"), Instant.now(), "Otra jornada", UUID.randomUUID(),
				admin.getId());

		String despues = informe(jornada.getId(), admin).andReturn().getResponse().getContentAsString();
		assertThat(despues).isEqualTo(antes);
		dinero(despues, "$.efectivo.saldoFinal", "14000");
		mvc.perform(get("/api/jornadas/informes").header("Authorization", "Bearer " + jwt.generar(admin)))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].jornadaId").value(jornada.getId()));
	}

	@Test
	void unaJornadaSinCerrarNoTieneInforme() throws Exception {
		informe(jornada.getId(), admin).andExpect(status().isNotFound());
	}

	private ResultActions informe(Long id, Usuario quien) throws Exception {
		return mvc.perform(get("/api/jornadas/" + id + "/informe").header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	@Test
	void laJornadaNuevaArrancaConLaBaseYElExcedenteQuedaComoIngreso() throws Exception {
		cerrar(cuerpo("4000", null), cajero).andExpect(status().isOk());

		String json = abrir(admin).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

		dinero(json, "$.saldoInicialEfectivo", "4000");
		dinero(json, "$.excedenteArrastrado", "10000");
		assertThat(saldos.saldos().efectivo()).isEqualByComparingTo("14000");
	}

	@Test
	void siElAdministradorRetiroElExcedenteNoHayIngresoAlAbrir() throws Exception {
		cerrar(cuerpo("4000", "10000"), admin).andExpect(status().isOk());
		long antes = movimientos.count();

		String json = abrir(admin).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

		dinero(json, "$.saldoInicialEfectivo", "4000");
		assertThat(movimientos.count()).isEqualTo(antes);
	}

	private ResultActions abrir(Usuario quien) throws Exception {
		return mvc.perform(post("/api/jornadas").header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	@Test
	void noSeAbreOtraJornadaSiLaAnteriorSigueAbierta() throws Exception {
		long antes = jornadas.count();

		abrir(admin).andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value(CierreJornadaException.ANTERIOR_ABIERTA));

		assertThat(jornadas.count()).isEqualTo(antes);
	}

}
