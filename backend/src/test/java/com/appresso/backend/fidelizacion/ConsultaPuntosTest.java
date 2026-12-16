package com.appresso.backend.fidelizacion;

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
 * SCRUM-172 y SCRUM-174 (HU 7.2.2, RF-55, RF-57): el cliente ve su saldo en "Mis puntos" y el
 * mesero o el administrador, al buscarlo por documento. Saldo en cero, saldo tras el último pago
 * confirmado (en menos de 2 s) y bloqueo a los roles sin permiso en las dos vistas.
 */
@SpringBootTest
@Transactional
class ConsultaPuntosTest {

	@MockitoBean
	PublicadorTiempoReal publicador;

	@Autowired WebApplicationContext context;
	@Autowired UsuarioRepository usuarios;
	@Autowired ClienteRepository clientes;
	@Autowired MesaRepository mesas;
	@Autowired ComandaRepository comandas;
	@Autowired PasswordEncoder codificador;
	@Autowired JwtService jwt;

	MockMvc mvc;
	Usuario cuentaCliente;
	Cliente cliente;
	Usuario cajero;
	Usuario mesero;
	Usuario admin;

	@BeforeEach
	void preparar() {
		mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
		cuentaCliente = cuenta(Rol.CLIENTE);
		cajero = cuenta(Rol.CAJERO);
		mesero = cuenta(Rol.MESERO);
		admin = cuenta(Rol.ADMINISTRADOR);
		Cliente c = new Cliente();
		c.setUsuario(cuentaCliente);
		c.setNombre("Ana");
		c.setApellido("Pérez");
		c.setDocumento("CP" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
		c.setCelular("3001234567");
		c.setAceptoTratamientoDatos(true);
		c.setFechaAceptacionDatos(Instant.now());
		cliente = clientes.saveAndFlush(c);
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

	private ResultActions misPuntos(Usuario quien) throws Exception {
		return mvc.perform(get("/api/clientes/yo").header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	private ResultActions buscar(Usuario quien) throws Exception {
		return mvc.perform(get("/api/clientes/" + cliente.getDocumento()).header("Authorization", "Bearer " + jwt.generar(quien)));
	}

	/** Una comanda lista del cliente, cobrada en efectivo por el cajero. */
	private void pagarUnaComanda() throws Exception {
		Mesa mesa = new Mesa();
		mesa.setNombre("Mesa " + UUID.randomUUID().toString().substring(0, 8));
		mesa.setEstado(EstadoMesa.OCUPADA);
		mesas.save(mesa);
		Comanda c = new Comanda();
		c.setMesa(mesa);
		c.setMesero(mesero);
		c.setEstado(EstadoComanda.LISTA);
		c.setSubtotal(new BigDecimal("9000.00"));
		c.setTotal(c.getSubtotal());
		c.setCliente(cliente);
		comandas.saveAndFlush(c);
		mvc.perform(post("/api/pagos/efectivo").contentType(MediaType.APPLICATION_JSON)
				.content("{\"comandaId\":" + c.getId() + "}")
				.header("Authorization", "Bearer " + jwt.generar(cajero)))
				.andExpect(status().isCreated());
	}

	// ------------------------------------------------------------------ saldo en cero

	@Test
	void unClienteNuevoVeCeroPuntosYNingunPedidoPagado() throws Exception {
		misPuntos(cuentaCliente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nombre").value("Ana"))
				.andExpect(jsonPath("$.puntos").value(0))
				.andExpect(jsonPath("$.pedidosPagados").value(0));
		buscar(mesero)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.puntos").value(0))
				.andExpect(jsonPath("$.pedidosPagados").value(0));
	}

	// ------------------------------------------------------------------ saldo tras el último pago

	@Test
	void elSaldoCoincideConElDelUltimoPagoConfirmadoEnLasDosVistasEnMenosDeDosSegundos() throws Exception {
		pagarUnaComanda();
		pagarUnaComanda();

		long inicio = System.nanoTime();
		pagarUnaComanda();
		misPuntos(cuentaCliente)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.puntos").value(3))
				.andExpect(jsonPath("$.pedidosPagados").value(3));
		assertThat((System.nanoTime() - inicio) / 1_000_000).isLessThan(2_000);

		for (Usuario personal : List.of(mesero, admin)) {
			long antes = System.nanoTime();
			buscar(personal)
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.puntos").value(3))
					.andExpect(jsonPath("$.pedidosPagados").value(3));
			assertThat((System.nanoTime() - antes) / 1_000_000).isLessThan(2_000);
		}
		assertThat(clientes.findById(cliente.getId()).orElseThrow().getPuntos()).isEqualTo(3);
	}

	@Test
	void conPuntosEnCeroTrasUnCanjeSigueConstandoQueYaTienePedidosPagados() throws Exception {
		pagarUnaComanda();
		// Un canje (7.3.1) le descuenta los puntos: el saldo vuelve a 0, pero ya no es un cliente nuevo.
		Cliente c = clientes.findById(cliente.getId()).orElseThrow();
		c.setPuntos(0);
		clientes.saveAndFlush(c);

		misPuntos(cuentaCliente)
				.andExpect(jsonPath("$.puntos").value(0))
				.andExpect(jsonPath("$.pedidosPagados").value(1));
	}

	@Test
	void losPedidosDeOtroClienteNoCuentan() throws Exception {
		pagarUnaComanda();
		Usuario otraCuenta = cuenta(Rol.CLIENTE);
		Cliente otro = new Cliente();
		otro.setUsuario(otraCuenta);
		otro.setNombre("Luis");
		otro.setApellido("Gómez");
		otro.setDocumento("CP" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
		otro.setCelular("3007654321");
		otro.setAceptoTratamientoDatos(true);
		otro.setFechaAceptacionDatos(Instant.now());
		clientes.saveAndFlush(otro);

		misPuntos(otraCuenta)
				.andExpect(jsonPath("$.puntos").value(0))
				.andExpect(jsonPath("$.pedidosPagados").value(0));
	}

	// ------------------------------------------------------------------ bloqueo a otros roles

	@Test
	void soloElClienteVeSusPuntosYSoloMeseroYAdministradorBuscan() throws Exception {
		for (Usuario sinPermiso : List.of(cajero, cuenta(Rol.COCINERO), mesero, admin)) {
			misPuntos(sinPermiso).andExpect(status().isForbidden());
		}
		for (Usuario sinPermiso : List.of(cajero, cuenta(Rol.COCINERO), cuentaCliente)) {
			buscar(sinPermiso)
					.andExpect(status().isForbidden())
					.andExpect(jsonPath("$.puntos").doesNotExist());
		}
		mvc.perform(get("/api/clientes/yo")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/clientes/" + cliente.getDocumento())).andExpect(status().isUnauthorized());
	}

}
