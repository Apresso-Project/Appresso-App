package com.appresso.backend.fidelizacion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/**
 * SCRUM-157 y SCRUM-161 (HU 7.2.1, RF-52): cada pago confirmado de una comanda vinculada suma
 * exactamente 1 punto al cliente; sin pago confirmado no se suma nada; un reintento no suma dos
 * veces; y el personal ve el saldo nuevo en la respuesta del cobro y al buscar al cliente.
 * Los pagos simultáneos están en {@link PuntosConcurrenciaTest}.
 */
@SpringBootTest
@Transactional
class AcumulacionPuntosTest {

	private static final BigDecimal TOTAL = new BigDecimal("12500.00");

	@MockitoBean
	PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired ClienteRepository clientes;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired RegistroAuditoriaRepository auditoria;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario cajero;
	Usuario mesero;
	Cliente cliente;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		cajero = cuenta(Rol.CAJERO);
		mesero = cuenta(Rol.MESERO);
		cliente = cliente(2);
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

	private Cliente cliente(int puntos) {
		Cliente c = new Cliente();
		c.setNombre("Ana");
		c.setApellido("Pérez");
		c.setDocumento(String.valueOf(1_000_000_000L + (long) (Math.random() * 8_999_999_999L)));
		c.setCelular("3001234567");
		c.setAceptoTratamientoDatos(true);
		c.setFechaAceptacionDatos(Instant.now());
		c.setPuntos(puntos);
		return clientes.saveAndFlush(c);
	}

	private Comanda comanda(EstadoComanda estado, Cliente de) {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		mesas.save(mesa);
		Comanda c = new Comanda();
		c.setMesa(mesa);
		c.setMesero(mesero);
		c.setEstado(estado);
		c.setSubtotal(TOTAL);
		c.setTotal(TOTAL);
		c.setCliente(de);
		return comandas.saveAndFlush(c);
	}

	private ResultActions pagar(String medio, String cuerpo, Usuario quien) throws Exception {
		return mvc.perform(post("/api/pagos/" + medio).contentType(MediaType.APPLICATION_JSON).content(cuerpo)
				.header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	private ResultActions pagar(String medio, Comanda c, Usuario quien) throws Exception {
		return pagar(medio, "{\"comandaId\":" + c.getId() + "}", quien);
	}

	private int puntos(Cliente c) {
		return clientes.findById(c.getId()).orElseThrow().getPuntos();
	}

	// ------------------------------------------------------------------ RF-52, criterio 1

	@Test
	void unPagoConfirmadoSumaExactamenteUnPuntoYLaRespuestaTraeElSaldoNuevo() throws Exception {
		Comanda c = comanda(EstadoComanda.LISTA, cliente);

		pagar("efectivo", c, cajero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.clienteId").value(cliente.getId()))
				.andExpect(jsonPath("$.clienteNombre").value("Ana Pérez"))
				.andExpect(jsonPath("$.clientePuntos").value(3));

		assertThat(puntos(cliente)).isEqualTo(3);
		assertThat(auditoria.findAll()).anySatisfy(r -> {
			assertThat(r.getTipoOperacion()).isEqualTo("PUNTOS_SUMADOS");
			assertThat(r.getEntidadId()).isEqualTo(cliente.getId());
			assertThat(r.getDetalle()).contains("comanda " + c.getId()).contains("2 → 3");
		});
	}

	@Test
	void tambienSumaUnaTransferenciaConfirmadaPorElMesero() throws Exception {
		Comanda c = comanda(EstadoComanda.LISTA, cliente);

		pagar("transferencia", c, mesero).andExpect(status().isCreated())
				.andExpect(jsonPath("$.clientePuntos").value(3));

		assertThat(puntos(cliente)).isEqualTo(3);
	}

	@Test
	void cadaComandaPagadaDelMismoClienteSumaSuPunto() throws Exception {
		pagar("efectivo", comanda(EstadoComanda.LISTA, cliente), cajero).andExpect(status().isCreated());
		pagar("efectivo", comanda(EstadoComanda.LISTA, cliente), cajero).andExpect(status().isCreated());
		pagar("transferencia", comanda(EstadoComanda.LISTA, cliente), mesero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.clientePuntos").value(5));

		assertThat(puntos(cliente)).isEqualTo(5);
	}

	@Test
	void elPersonalVeElSaldoNuevoAlBuscarAlClienteEnMenosDeDosSegundos() throws Exception {
		Comanda c = comanda(EstadoComanda.LISTA, cliente);
		long inicio = System.nanoTime();

		pagar("efectivo", c, cajero).andExpect(status().isCreated());
		mvc.perform(get("/api/clientes/" + cliente.getDocumento())
				.header("Authorization", "Bearer " + jwt.generar(mesero)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.puntos").value(3));

		assertThat((System.nanoTime() - inicio) / 1_000_000).isLessThan(2_000);
	}

	// ------------------------------------------------------------------ RF-52, criterio 2: sin pago, sin puntos

	@Test
	void unaComandaSinClienteNoSumaANadieYNoTraeDatosDeCliente() throws Exception {
		Comanda c = comanda(EstadoComanda.LISTA, null);

		pagar("efectivo", c, cajero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.clienteId").isEmpty())
				.andExpect(jsonPath("$.clientePuntos").isEmpty());

		assertThat(puntos(cliente)).isEqualTo(2);
		assertThat(auditoria.findAll()).noneMatch(r -> "PUNTOS_SUMADOS".equals(r.getTipoOperacion()));
	}

	@Test
	void unaComandaQueNoSePudoPagarNoModificaLosPuntos() throws Exception {
		// Aún en cocina, o cerrada sin pago (cancelada): el cobro se rechaza y los puntos no cambian.
		pagar("efectivo", comanda(EstadoComanda.ENVIADA, cliente), cajero).andExpect(status().isConflict());
		pagar("efectivo", comanda(EstadoComanda.EN_PREPARACION, cliente), cajero).andExpect(status().isConflict());
		pagar("efectivo", comanda(EstadoComanda.CERRADA, cliente), cajero).andExpect(status().isConflict());
		// El total cambió mientras se cobraba.
		Comanda c = comanda(EstadoComanda.LISTA, cliente);
		pagar("efectivo", "{\"comandaId\":" + c.getId() + ",\"totalEsperado\":1000}", cajero)
				.andExpect(status().isConflict());
		// Un mesero no puede cobrar en efectivo.
		pagar("efectivo", c, mesero).andExpect(status().isForbidden());

		assertThat(puntos(cliente)).isEqualTo(2);
	}

	@Test
	void unReintentoDelMismoPagoNoSumaOtraVez() throws Exception {
		Comanda c = comanda(EstadoComanda.LISTA, cliente);
		String cuerpo = "{\"comandaId\":" + c.getId() + ",\"identificadorOperacion\":\"" + UUID.randomUUID() + "\"}";

		pagar("efectivo", cuerpo, cajero).andExpect(status().isCreated()).andExpect(jsonPath("$.clientePuntos").value(3));
		// Se cayó la red y la app reenvía lo mismo: 200 con el mismo saldo.
		pagar("efectivo", cuerpo, cajero).andExpect(status().isOk()).andExpect(jsonPath("$.clientePuntos").value(3));
		// Otro intento distinto de cobrar la misma comanda: 409.
		pagar("efectivo", c, cajero).andExpect(status().isConflict());

		assertThat(puntos(cliente)).isEqualTo(3);
	}

	@Test
	void unClienteQueSuprimioSusDatosNoAcumulaNiApareceEnElCobro() throws Exception {
		Cliente anonimizado = cliente(4);
		anonimizado.setAceptoTratamientoDatos(false);
		clientes.saveAndFlush(anonimizado);
		Comanda c = comanda(EstadoComanda.LISTA, anonimizado);

		pagar("efectivo", c, cajero)
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.clienteId").isEmpty())
				.andExpect(jsonPath("$.clienteNombre").isEmpty());

		assertThat(puntos(anonimizado)).isEqualTo(4);
	}

}
