package com.appresso.backend.caja;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.auth.JwtService;
import com.appresso.backend.comandas.Comanda;
import com.appresso.backend.comandas.ComandaRepository;
import com.appresso.backend.comandas.EstadoComanda;
import com.appresso.backend.comandas.EstadoMesa;
import com.appresso.backend.comandas.Mesa;
import com.appresso.backend.comandas.MesaRepository;
import com.appresso.backend.tiemporeal.PublicadorTiempoReal;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;
import com.jayway.jsonpath.JsonPath;

/**
 * Pago por transferencia con QR (6.2.1): quién ve y configura el QR (SCRUM-152) y el flujo completo
 * QR → confirmación manual → saldo de transferencias (SCRUM-156). Usan la cadena de seguridad real y
 * se deshacen al terminar cada prueba.
 */
@SpringBootTest
@Transactional
class QrTransferenciaTest {

	private static final String URL_QR = "https://caffebar.example/qr-pago.png";
	private static final BigDecimal TOTAL = new BigDecimal("18000.00");

	@MockitoBean
	PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired PagoRepository pagos;
	@Autowired JornadaRepository jornadas;
	@Autowired MovimientoCajaRepository movimientos;
	@Autowired ConfiguracionEstablecimientoRepository configuraciones;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario admin;
	Usuario cajero;
	Usuario mesero;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		configuraciones.deleteAll();
		admin = cuenta(Rol.ADMINISTRADOR);
		cajero = cuenta(Rol.CAJERO);
		mesero = cuenta(Rol.MESERO);
	}

	// ------------------------------------------------------------------ utilidades

	private Usuario cuenta(Rol rol) {
		Usuario u = new Usuario();
		u.setNombre("Cuenta " + rol);
		u.setCorreo(rol.name().toLowerCase() + "." + UUID.randomUUID() + "@appresso.test");
		u.setContrasenaHash(codificador.encode("Clave-Segura-1"));
		u.setRol(rol);
		u.setActivo(true);
		return usuarios.save(u);
	}

	private Comanda comandaLista() {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		mesas.save(mesa);
		Comanda c = new Comanda();
		c.setMesa(mesa);
		c.setMesero(mesero);
		c.setEstado(EstadoComanda.LISTA);
		c.setSubtotal(TOTAL);
		c.setTotal(TOTAL);
		return comandas.save(c);
	}

	private void jornadaAbierta(String efectivoInicial) {
		Jornada j = new Jornada();
		j.setEstado(EstadoJornada.ABIERTA);
		j.setFechaApertura(Instant.now());
		j.setSaldoInicialEfectivo(new BigDecimal(efectivoInicial));
		j.setAbiertaPor(admin);
		jornadas.save(j);
	}

	private void qrConfigurado() {
		ConfiguracionEstablecimiento c = new ConfiguracionEstablecimiento();
		c.setNombre("CaffeBar");
		c.setQrPagoUrl(URL_QR);
		configuraciones.save(c);
	}

	private MockHttpServletRequestBuilder conSesion(MockHttpServletRequestBuilder peticion, Usuario quien) {
		return quien == null ? peticion : peticion.header("Authorization", "Bearer " + jwt.generar(quien));
	}

	private ResultActions verQr(Usuario quien) throws Exception {
		return mvc.perform(conSesion(get("/api/caja/qr"), quien));
	}

	private ResultActions configurarQr(String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(conSesion(put("/api/caja/qr").contentType(MediaType.APPLICATION_JSON).content(cuerpo), quien));
	}

	private ResultActions confirmarTransferencia(Long comandaId, String identificador, Usuario quien) throws Exception {
		String cuerpo = "{\"comandaId\":" + comandaId + ",\"identificadorOperacion\":\"" + identificador
				+ "\",\"totalEsperado\":\"" + TOTAL.toPlainString() + "\"}";
		return mvc.perform(conSesion(post("/api/pagos/transferencia").contentType(MediaType.APPLICATION_JSON)
				.content(cuerpo), quien));
	}

	private BigDecimal saldo(String campo) throws Exception {
		String json = verSaldos().andReturn().getResponse().getContentAsString();
		Number n = JsonPath.read(json, "$." + campo);
		return new BigDecimal(n.toString());
	}

	private ResultActions verSaldos() throws Exception {
		return mvc.perform(conSesion(get("/api/caja/saldos"), admin)).andExpect(status().isOk());
	}

	// ------------------------------------------------------------------ consultar el QR (SCRUM-152)

	@Test
	void meseroCajeroYAdministradorVenElQrConfigurado() throws Exception {
		qrConfigurado();
		for (Usuario quien : new Usuario[] { mesero, cajero, admin }) {
			verQr(quien).andExpect(status().isOk())
					.andExpect(jsonPath("$.configurado").value(true))
					.andExpect(jsonPath("$.nombreEstablecimiento").value("CaffeBar"))
					.andExpect(jsonPath("$.qrPagoUrl").value(URL_QR));
		}
	}

	@Test
	void cocineroYClienteNoVenElQrYSinSesionResponde401() throws Exception {
		qrConfigurado();
		verQr(cuenta(Rol.COCINERO)).andExpect(status().isForbidden());
		verQr(cuenta(Rol.CLIENTE)).andExpect(status().isForbidden());
		verQr(null).andExpect(status().isUnauthorized());
	}

	@Test
	void sinConfiguracionAvisaQueFaltaElQr() throws Exception {
		verQr(mesero).andExpect(status().isOk())
				.andExpect(jsonPath("$.configurado").value(false))
				.andExpect(jsonPath("$.qrPagoUrl").doesNotExist());
	}

	@Test
	void unaConfiguracionSinDireccionTampocoCuentaComoConfigurada() throws Exception {
		ConfiguracionEstablecimiento c = new ConfiguracionEstablecimiento();
		c.setNombre("CaffeBar");
		c.setQrPagoUrl("   ");
		configuraciones.save(c);

		verQr(cajero).andExpect(status().isOk())
				.andExpect(jsonPath("$.configurado").value(false))
				.andExpect(jsonPath("$.nombreEstablecimiento").value("CaffeBar"));
	}

	@Test
	void verElQrNoCreaPagosNiMueveSaldos() throws Exception {
		qrConfigurado();
		jornadaAbierta("50000.00");
		BigDecimal efectivo = saldo("efectivo");
		BigDecimal transferencias = saldo("transferencias");
		long pagosAntes = pagos.count();
		long movimientosAntes = movimientos.count();

		verQr(mesero).andExpect(status().isOk());
		verQr(cajero).andExpect(status().isOk());

		assertThat(pagos.count()).isEqualTo(pagosAntes);
		assertThat(movimientos.count()).isEqualTo(movimientosAntes);
		assertThat(saldo("efectivo")).isEqualByComparingTo(efectivo);
		assertThat(saldo("transferencias")).isEqualByComparingTo(transferencias);
	}

	// ------------------------------------------------------------------ configurar el QR

	@Test
	void elAdministradorConfiguraElQrYQuedaEnAuditoria() throws Exception {
		configurarQr("{\"nombre\":\" CaffeBar \",\"qrPagoUrl\":\" " + URL_QR + " \"}", admin)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.configurado").value(true))
				.andExpect(jsonPath("$.nombreEstablecimiento").value("CaffeBar"))
				.andExpect(jsonPath("$.qrPagoUrl").value(URL_QR));

		verQr(mesero).andExpect(jsonPath("$.qrPagoUrl").value(URL_QR));
		assertThat(auditoria.findAll()).anyMatch(r -> "QR_PAGO_CONFIGURADO".equals(r.getTipoOperacion())
				&& r.getUsuario().getId().equals(admin.getId()));
	}

	@Test
	void configurarDeNuevoReemplazaLaMismaFila() throws Exception {
		qrConfigurado();
		String otra = "https://caffebar.example/qr-nuevo.png";

		configurarQr("{\"nombre\":\"CaffeBar\",\"qrPagoUrl\":\"" + otra + "\"}", admin).andExpect(status().isOk());

		assertThat(configuraciones.count()).isEqualTo(1);
		verQr(cajero).andExpect(jsonPath("$.qrPagoUrl").value(otra));
	}

	@Test
	void soloElAdministradorConfiguraElQr() throws Exception {
		String cuerpo = "{\"nombre\":\"CaffeBar\",\"qrPagoUrl\":\"" + URL_QR + "\"}";
		configurarQr(cuerpo, cajero).andExpect(status().isForbidden());
		configurarQr(cuerpo, mesero).andExpect(status().isForbidden());
		configurarQr(cuerpo, cuenta(Rol.COCINERO)).andExpect(status().isForbidden());
		configurarQr(cuerpo, cuenta(Rol.CLIENTE)).andExpect(status().isForbidden());
		configurarQr(cuerpo, null).andExpect(status().isUnauthorized());
		assertThat(configuraciones.count()).isZero();
	}

	@Test
	void elQrDebeServirsePorHttps() throws Exception {
		for (String url : new String[] { "http://caffebar.example/qr.png", "ftp://caffebar.example/qr.png",
				"javascript:alert(1)", "https://", "qr.png" }) {
			configurarQr("{\"nombre\":\"CaffeBar\",\"qrPagoUrl\":\"" + url + "\"}", admin)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.campos.qrPagoUrl").exists());
		}
		configurarQr("{\"nombre\":\" \",\"qrPagoUrl\":\"" + URL_QR + "\"}", admin)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.campos.nombre").exists());
		configurarQr("{roto", admin).andExpect(status().isBadRequest());
		assertThat(configuraciones.count()).isZero();
	}

	// ------------------------------------------------------------------ flujo completo (SCRUM-156)

	@Test
	void soloLaConfirmacionSumaATransferenciasUnaSolaVezYElEfectivoQuedaIgual() throws Exception {
		qrConfigurado();
		jornadaAbierta("50000.00");
		Comanda c = comandaLista();
		BigDecimal efectivo = saldo("efectivo");
		BigDecimal transferencias = saldo("transferencias");

		// 1. Se muestra el QR: todavía no hay pago.
		verQr(mesero).andExpect(status().isOk()).andExpect(jsonPath("$.configurado").value(true));
		assertThat(pagos.findByComandaId(c.getId())).isEmpty();
		assertThat(saldo("transferencias")).isEqualByComparingTo(transferencias);

		// 2. El mesero revisa el comprobante y confirma: suma exactamente el total.
		String identificador = UUID.randomUUID().toString();
		confirmarTransferencia(c.getId(), identificador, mesero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.medio").value("TRANSFERENCIA"))
				.andExpect(jsonPath("$.valor").value(18000.0))
				.andExpect(jsonPath("$.comandaEstado").value("CERRADA"));
		BigDecimal despues = transferencias.add(TOTAL);
		assertThat(saldo("transferencias")).isEqualByComparingTo(despues);
		assertThat(saldo("efectivo")).isEqualByComparingTo(efectivo);

		// 3. Doble confirmación desde otro teléfono (otro intento): rechazada, el saldo no cambia.
		confirmarTransferencia(c.getId(), UUID.randomUUID().toString(), cajero)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.mensaje").value("Esta comanda ya fue pagada."));
		// 4. Reintento del mismo intento (la red falló): devuelve el pago anterior sin sumar otra vez.
		confirmarTransferencia(c.getId(), identificador, mesero).andExpect(status().isOk());

		assertThat(saldo("transferencias")).isEqualByComparingTo(despues);
		assertThat(saldo("efectivo")).isEqualByComparingTo(efectivo);
		assertThat(movimientos.findAll().stream()
				.filter(m -> m.getPago() != null && m.getPago().getComanda().getId().equals(c.getId()))).hasSize(1);
	}

	@Test
	void cadaTransferenciaConfirmadaSumaExactamenteSuValor() throws Exception {
		jornadaAbierta("0.00");
		BigDecimal transferencias = saldo("transferencias");

		confirmarTransferencia(comandaLista().getId(), UUID.randomUUID().toString(), mesero).andExpect(status().isCreated());
		confirmarTransferencia(comandaLista().getId(), UUID.randomUUID().toString(), cajero).andExpect(status().isCreated());
		confirmarTransferencia(comandaLista().getId(), UUID.randomUUID().toString(), admin).andExpect(status().isCreated());

		assertThat(saldo("transferencias")).isEqualByComparingTo(transferencias.add(TOTAL.multiply(BigDecimal.valueOf(3))));
		assertThat(saldo("efectivo")).isEqualByComparingTo("0.00");
	}

}
