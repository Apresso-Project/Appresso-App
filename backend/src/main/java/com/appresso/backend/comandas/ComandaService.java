package com.appresso.backend.comandas;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.fidelizacion.Cliente;
import com.appresso.backend.fidelizacion.ClienteRepository;
import com.appresso.backend.fidelizacion.DocumentoIdentidad;
import com.appresso.backend.fidelizacion.Recompensa;
import com.appresso.backend.fidelizacion.RecompensaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.inventario.ProductoService;
import com.appresso.backend.tiemporeal.ComandaEventoDatos;
import com.appresso.backend.tiemporeal.ComandaEventoDatos.ItemAgregado;
import com.appresso.backend.tiemporeal.PublicadorTiempoReal;
import com.appresso.backend.tiemporeal.TipoEvento;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Servicio base de comandas. Cada operación guarda el cambio y, cuando la transacción
 * hace commit, avisa a los dispositivos por tiempo real (SCRUM-28).
 *
 * <p>Reglas tomadas de los RF: RF-15 (una comanda activa por mesa), RF-16 y RF-12 (no pedir más de
 * las existencias ni productos desactivados; observaciones de hasta 100 caracteres), RF-17 (total),
 * RF-18 (al enviar se descuenta el inventario), RF-20 (se puede agregar a una comanda enviada y no
 * pagada) y RF-COMANDA-ESTADO (transiciones por rol). Los controladores, y convertir los errores en
 * código 400, los agregan las historias 3.1.1 / 4.1.1.</p>
 */
@Service
public class ComandaService {

	/** Producto pedido al crear o ampliar una comanda. */
	public record ItemSolicitado(Long productoId, int cantidad, String observaciones) {
	}

	private final ComandaRepository comandas;
	private final MesaRepository mesas;
	private final ProductoRepository productos;
	private final UsuarioRepository usuarios;
	private final ClienteRepository clientes;
	private final RecompensaRepository recompensas;
	private final HistorialComandaRepository historial;
	private final ItemEliminadoComandaRepository eliminados;
	private final ProductoService productoService;
	private final PublicadorTiempoReal publicador;
	private final Clock reloj;

	public ComandaService(ComandaRepository comandas, MesaRepository mesas, ProductoRepository productos,
			UsuarioRepository usuarios, ClienteRepository clientes, RecompensaRepository recompensas,
			HistorialComandaRepository historial, ItemEliminadoComandaRepository eliminados,
			ProductoService productoService, PublicadorTiempoReal publicador, Clock reloj) {
		this.comandas = comandas;
		this.mesas = mesas;
		this.productos = productos;
		this.usuarios = usuarios;
		this.clientes = clientes;
		this.recompensas = recompensas;
		this.historial = historial;
		this.eliminados = eliminados;
		this.productoService = productoService;
		this.publicador = publicador;
		this.reloj = reloj;
	}

	/** Crea una comanda PENDIENTE sin cliente ni descuento. */
	@Transactional
	public Comanda crear(Long mesaId, Long meseroId, List<ItemSolicitado> items) {
		return crear(mesaId, meseroId, null, null, items, null);
	}

	/**
	 * Crea una comanda PENDIENTE, ocupa la mesa y publica COMANDA_CREADA. Calcula subtotales, subtotal,
	 * descuento y total (RF-17). Si se pide un descuento ({@code recompensaId}) y no es autorizado
	 * (recompensa inexistente, inactiva, vencida, que no es descuento, sin cliente o sin puntos mínimos)
	 * se rechaza con 400 y no se crea nada.
	 */
	@Transactional
	public Comanda crear(Long mesaId, Long meseroId, Long clienteId, Long recompensaId, List<ItemSolicitado> items,
			BigDecimal totalEsperado) {
		Mesa mesa = mesas.bloquearPorId(mesaId).orElseThrow(() -> new SolicitudComandaInvalidaException("mesaId",
				"La mesa " + mesaId + " no existe"));
		Usuario mesero = usuarios.findById(meseroId).orElseThrow(() -> noExiste("Usuario", meseroId));
		if (items == null || items.isEmpty()) {
			throw new SolicitudComandaInvalidaException("items", "La comanda debe tener al menos un producto");
		}
		if (comandas.existsByMesaIdAndEstadoNot(mesaId, EstadoComanda.CERRADA)) {
			throw new ConflictoComandaException("mesaId", "La mesa " + mesa.getNombre() + " ya tiene una comanda abierta");
		}
		Cliente cliente = clienteId == null ? null : clientes.findById(clienteId)
				.orElseThrow(() -> new SolicitudComandaInvalidaException("clienteId", "El cliente " + clienteId + " no existe"));
		Recompensa recompensa = null;
		if (recompensaId != null) {
			if (cliente == null) {
				throw new SolicitudComandaInvalidaException("recompensaId", "Para aplicar un descuento indica el cliente");
			}
			recompensa = recompensas.findById(recompensaId).orElseThrow(() -> new SolicitudComandaInvalidaException(
					"recompensaId", "La recompensa " + recompensaId + " no existe"));
			CalculadoraComanda.validarAutorizado(recompensa, cliente.getPuntos(), LocalDate.now(reloj));
		}

		Comanda comanda = new Comanda();
		comanda.setFechaCreacion(reloj.instant());
		comanda.setMesa(mesa);
		comanda.setMesero(mesero);
		comanda.setCliente(cliente);
		comanda.setRecompensa(recompensa);
		List<ItemAgregado> agregados = new ArrayList<>();
		for (ItemSolicitado item : items) {
			comanda.agregarDetalle(nuevoDetalle(comanda, item, false));
			agregados.add(aItem(item));
		}
		recalcular(comanda);
		if (totalEsperado != null && totalEsperado.compareTo(comanda.getTotal()) != 0) {
			throw new ConflictoComandaException("totalEsperado", "El total cambió. Revisa los precios actualizados.");
		}
		mesa.setEstado(EstadoMesa.OCUPADA);
		comandas.save(comanda);
		registrar(comanda, null, EstadoComanda.PENDIENTE, "Comanda creada", mesero);

		publicador.publicarComanda(TipoEvento.COMANDA_CREADA, datos(comanda, null, agregados));
		return comanda;
	}

	/**
	 * Avanza el pedido de PENDIENTE a LISTA. El pago y la cancelación tienen sus propias operaciones.
	 * Cada transición la ejecuta solo su rol (o el administrador), según {@link PoliticaTransiciones};
	 * una transición inválida lanza {@link TransicionInvalidaException} (400).
	 * Al enviarla se descuenta el inventario (RF-18) y se guarda la hora de envío.
	 */
	@Transactional
	public Comanda cambiarEstado(Long comandaId, EstadoComanda nuevo, Long usuarioId) {
		return aplicarCambio(comandaId, nuevo, usuarioId, false);
	}

	/**
	 * Cambio de estado desde la pantalla de cocina (RF-25): solo {@code ENVIADA → EN_PREPARACION} (inicia
	 * la preparación) y {@code EN_PREPARACION → LISTA} (la termina), por un cocinero o el administrador.
	 * Cualquier otra transición lanza {@link TransicionInvalidaException} (400). Cada cambio queda en el
	 * historial con la fecha y hora y el usuario, y se publica {@code COMANDA_ESTADO_CAMBIADO} para que el
	 * mesero lo vea sin recargar (RF-26).
	 */
	@Transactional
	public Comanda cambiarPreparacion(Long comandaId, EstadoComanda nuevo, Long usuarioId) {
		return aplicarCambio(comandaId, nuevo, usuarioId, true);
	}

	private Comanda aplicarCambio(Long comandaId, EstadoComanda nuevo, Long usuarioId, boolean desdeCocina) {
		Comanda comanda = comandas.bloquearPorId(comandaId).orElseThrow(() -> noExiste("Comanda", comandaId));
		Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> noExiste("Usuario", usuarioId));
		EstadoComanda anterior = comanda.getEstado();
		if (desdeCocina) {
			PoliticaTransiciones.validarPreparacion(anterior, nuevo, usuario.getRol());
		} else {
			PoliticaTransiciones.validar(anterior, nuevo, usuario.getRol());
		}

		if (nuevo == EstadoComanda.ENVIADA && comanda.getDetalles().isEmpty()) {
			throw new TransicionInvalidaException("No se puede enviar una comanda vacía");
		}

		comanda.setEstado(nuevo);
		if (nuevo == EstadoComanda.ENVIADA) {
			comanda.setFechaEnvio(reloj.instant());
			// Las comandas toman los bloqueos de productos en el mismo orden.
			List<DetalleComanda> detalles = comanda.getDetalles().stream()
					.sorted(Comparator.comparing(d -> d.getProducto().getId()))
					.toList();
			for (DetalleComanda d : detalles) {
				productoService.descontarPorVenta(d.getProducto().getId(), d.getCantidad(), comanda, usuario);
			}
		}
		registrar(comanda, anterior, nuevo, descripcionDelCambio(nuevo, desdeCocina), usuario);

		publicador.publicarComanda(TipoEvento.COMANDA_ESTADO_CAMBIADO, datos(comanda, anterior, List.of()));
		return comanda;
	}

	private static String descripcionDelCambio(EstadoComanda nuevo, boolean desdeCocina) {
		if (!desdeCocina) {
			return "Cambio de estado";
		}
		return nuevo == EstadoComanda.EN_PREPARACION ? "Preparación iniciada" : "Comanda lista";
	}

	/** Vincula una comanda activa a un cliente por documento (RF-22). */
	@Transactional
	public Cliente vincularCliente(Long comandaId, String documento, Long usuarioId) {
		String normalizado = DocumentoIdentidad.normalizar(documento);
		if (!DocumentoIdentidad.esValido(normalizado)) {
			throw new SolicitudComandaInvalidaException("documento", DocumentoIdentidad.MENSAJE_INVALIDO);
		}
		Comanda comanda = comandas.bloquearPorId(comandaId).orElseThrow(() -> noExiste("Comanda", comandaId));
		EstadoComanda estado = comanda.getEstado();
		if (estado == EstadoComanda.CERRADA) {
			throw new ConflictoComandaException("Una comanda cerrada no admite cambios de cliente");
		}
		Cliente cliente = clientes.bloquearRegistradoPorDocumento(normalizado)
				.orElseThrow(() -> new EntityNotFoundException("Cliente no encontrado"));
		if (comanda.getCliente() != null && cliente.getId().equals(comanda.getCliente().getId())) {
			return cliente;
		}
		if (comanda.getRecompensa() != null) {
			throw new ConflictoComandaException("documento", "No se puede cambiar el cliente de una comanda con recompensa");
		}
		Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> noExiste("Usuario", usuarioId));
		comanda.setCliente(cliente);
		registrar(comanda, estado, estado, "Cliente vinculado", usuario);
		return cliente;
	}

	/**
	 * Cierra una comanda LISTA porque su pago quedó confirmado (RF-28): la deja CERRADA, libera la mesa,
	 * guarda el historial y publica COMANDA_ESTADO_CAMBIADO. Solo la usa el registro de pagos, que ya
	 * validó quién puede cobrar y con qué medio; por eso no consulta {@link PoliticaTransiciones}.
	 */
	@Transactional
	public Comanda cerrarPorPago(Comanda comanda, Usuario usuario) {
		EstadoComanda anterior = comanda.getEstado();
		if (anterior != EstadoComanda.LISTA) {
			throw new TransicionInvalidaException("Solo se puede pagar una comanda LISTA, no una " + anterior);
		}
		comanda.setEstado(EstadoComanda.CERRADA);
		comanda.getMesa().setEstado(EstadoMesa.DISPONIBLE);
		registrar(comanda, anterior, EstadoComanda.CERRADA, "Pago confirmado", usuario);
		publicador.publicarComanda(TipoEvento.COMANDA_ESTADO_CAMBIADO, datos(comanda, anterior, List.of()));
		return comanda;
	}

	/** Agrega un producto. Igual que {@link #agregarProductos} con uno solo. */
	@Transactional
	public Comanda agregarProducto(Long comandaId, ItemSolicitado item, Long usuarioId) {
		return agregarProductos(comandaId, List.of(item), usuarioId);
	}

	/**
	 * Agrega productos a una comanda enviada o en preparación (RF-20). Todo o nada: si un producto no
	 * se puede agregar, no se agrega ninguno.
	 * <ul>
	 * <li>Las líneas que ya estaban no se tocan (los ítems en preparación no se alteran).</li>
	 * <li>Las nuevas líneas se marcan para cocina y se descuentan del inventario de inmediato.</li>
	 * <li>Recalcula subtotal, descuento y total; deja constancia en el historial y publica
	 * COMANDA_MODIFICADA con lo agregado.</li>
	 * </ul>
	 */
	@Transactional
	public Comanda agregarProductos(Long comandaId, List<ItemSolicitado> items, Long usuarioId) {
		Comanda comanda = comandas.bloquearPorId(comandaId).orElseThrow(() -> noExiste("Comanda", comandaId));
		Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> noExiste("Usuario", usuarioId));
		validarModificable(comanda.getEstado());
		if (comanda.getEstado() == EstadoComanda.LISTA) {
			throw new ConflictoComandaException("La comanda ya está lista y no se pueden agregar productos");
		}
		if (items == null || items.isEmpty()) {
			throw new SolicitudComandaInvalidaException("items", "Indica al menos un producto para agregar");
		}
		List<ItemAgregado> agregados = new ArrayList<>();
		// Los productos se bloquean siempre en el mismo orden (por id), como al enviar.
		List<ItemSolicitado> ordenados = items.stream()
				.sorted(Comparator.comparing(ItemSolicitado::productoId, Comparator.nullsLast(Comparator.naturalOrder())))
				.toList();
		for (ItemSolicitado item : ordenados) {
			DetalleComanda detalle = nuevoDetalle(comanda, item, true);
			comanda.agregarDetalle(detalle);
			productoService.descontarPorVenta(item.productoId(), item.cantidad(), comanda, usuario);
			agregados.add(aItem(item));
		}
		recalcular(comanda);
		// Las líneas nuevas se insertan ya, así la respuesta trae su id (la app lo usa para quitarlas).
		comandas.flush();
		registrar(comanda, comanda.getEstado(), comanda.getEstado(), recortar("Productos agregados: "
				+ String.join(", ", ordenados.stream().map(i -> i.cantidad() + " x producto " + i.productoId()).toList())),
				usuario);

		publicador.publicarComanda(TipoEvento.COMANDA_MODIFICADA, datos(comanda, null, agregados));
		return comanda;
	}

	/**
	 * Retira una línea de una comanda enviada y abierta. Repone las unidades, recalcula los importes
	 * y conserva los datos de la línea para que Cocina pueda marcarla como eliminada.
	 */
	@Transactional
	public Comanda quitarLinea(Long comandaId, Long lineaId, Long usuarioId) {
		Comanda comanda = comandas.bloquearPorId(comandaId).orElseThrow(() -> noExiste("Comanda", comandaId));
		Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> noExiste("Usuario", usuarioId));
		EstadoComanda estado = comanda.getEstado();
		validarModificable(estado);
		DetalleComanda linea = comanda.getDetalles().stream()
				.filter(d -> d.getId().equals(lineaId))
				.findFirst()
				.orElseThrow(() -> noExiste("Línea", lineaId));
		String descripcion = linea.getCantidad() + " x " + linea.getProducto().getNombre();
		productoService.reponerPorAnulacion(linea.getProducto().getId(), linea.getCantidad(), comanda, usuario,
				"Producto quitado de la comanda " + comanda.getId());
		eliminados.save(ItemEliminadoComanda.de(linea, usuario, reloj.instant()));
		comanda.quitarDetalle(linea);
		recalcular(comanda);
		registrar(comanda, estado, estado, recortar("Producto quitado: " + descripcion), usuario);

		ItemAgregado quitado = new ItemAgregado(linea.getProducto().getId(), linea.getCantidad(), linea.getObservaciones());
		publicador.publicarComanda(TipoEvento.COMANDA_MODIFICADA, new ComandaEventoDatos(
				comanda.getId(), comanda.getMesa().getId(), estado.name(), null, comanda.getTotal(),
				List.of(), List.of(quitado)));
		return comanda;
	}

	private static void validarModificable(EstadoComanda estado) {
		if (estado == EstadoComanda.CERRADA) {
			throw new ConflictoComandaException("La comanda ya está cerrada y no se puede modificar");
		}
		if (estado == EstadoComanda.PENDIENTE) {
			throw new ConflictoComandaException("Confirma el envío antes de modificar la comanda");
		}
	}

	/**
	 * Cancela una comanda activa (RF-63, entregable 4.2.2): la deja CERRADA, libera la mesa y, si ya se
	 * había enviado a cocina, devuelve al inventario todo lo descontado. Queda en el historial con el
	 * motivo y se publica COMANDA_CANCELADA, así desaparece de cocina en todos los dispositivos.
	 * Una comanda ya cerrada (pagada o cancelada) no se puede cancelar (409).
	 */
	@Transactional
	public Comanda cancelar(Long comandaId, String motivo, Long usuarioId) {
		Comanda comanda = comandas.bloquearPorId(comandaId).orElseThrow(() -> noExiste("Comanda", comandaId));
		Usuario usuario = usuarios.findById(usuarioId).orElseThrow(() -> noExiste("Usuario", usuarioId));
		EstadoComanda anterior = comanda.getEstado();
		if (anterior == EstadoComanda.CERRADA) {
			throw new ConflictoComandaException("La comanda ya está cerrada (pagada o cancelada)");
		}
		if (anterior != EstadoComanda.PENDIENTE) {
			// Lo enviado ya se había descontado (al enviar o al agregar después del envío).
			List<DetalleComanda> detalles = comanda.getDetalles().stream()
					.sorted(Comparator.comparing(d -> d.getProducto().getId()))
					.toList();
			for (DetalleComanda d : detalles) {
				productoService.reponerPorAnulacion(d.getProducto().getId(), d.getCantidad(), comanda, usuario,
						"Cancelación de la comanda " + comanda.getId());
			}
		}
		comanda.setEstado(EstadoComanda.CERRADA);
		comanda.getMesa().setEstado(EstadoMesa.DISPONIBLE);
		String texto = motivo == null || motivo.isBlank() ? "Comanda cancelada" : "Comanda cancelada: " + motivo.strip();
		registrar(comanda, anterior, EstadoComanda.CERRADA, recortar(texto), usuario);

		publicador.publicarComanda(TipoEvento.COMANDA_CANCELADA, datos(comanda, anterior, List.of()));
		return comanda;
	}

	/** La descripción del historial admite 255 caracteres. */
	private static String recortar(String texto) {
		return texto.length() <= 255 ? texto : texto.substring(0, 252) + "...";
	}

	private DetalleComanda nuevoDetalle(Comanda comanda, ItemSolicitado item, boolean despuesDeEnvio) {
		if (item.cantidad() < 1) {
			throw new SolicitudComandaInvalidaException("items", "La cantidad debe ser al menos 1");
		}
		if (item.observaciones() != null && item.observaciones().length() > 100) {
			throw new SolicitudComandaInvalidaException("items", "Las observaciones no pueden superar 100 caracteres");
		}
		Producto producto = (despuesDeEnvio ? productos.bloquearPorId(item.productoId()) : productos.findById(item.productoId()))
				.orElseThrow(() -> new SolicitudComandaInvalidaException("items",
						"El producto " + item.productoId() + " no existe"));
		// Un producto de una categoría desactivada no aparece en el menú (3.1.1) y tampoco se puede pedir.
		if (!producto.isActivo() || !producto.getCategoria().isActiva()) {
			throw new ConflictoComandaException("items", "El producto " + producto.getNombre() + " no está disponible");
		}
		// Mientras la comanda no se envía, el stock aún no se ha descontado: se suma lo ya pedido.
		long yaPedido = despuesDeEnvio ? 0 : comanda.getDetalles().stream()
				.filter(d -> d.getProducto().getId().equals(producto.getId()))
				.mapToLong(DetalleComanda::getCantidad).sum();
		if (yaPedido + item.cantidad() > producto.getStockActual()) {
			throw new ConflictoComandaException("items", "No hay suficiente stock de " + producto.getNombre()
					+ ": quedan " + producto.getStockActual());
		}
		DetalleComanda detalle = new DetalleComanda();
		detalle.setProducto(producto);
		detalle.setCantidad(item.cantidad());
		detalle.setPrecioUnitario(producto.getPrecio());
		detalle.setObservaciones(item.observaciones());
		detalle.setAgregadoDespuesDeEnvio(despuesDeEnvio);
		return detalle;
	}

	/** Subtotal, descuento y total salen siempre de las líneas y de la recompensa (RF-17). */
	private void recalcular(Comanda comanda) {
		CalculadoraComanda.Importes importes = CalculadoraComanda.calcular(comanda.getDetalles(), comanda.getRecompensa());
		comanda.setSubtotal(importes.subtotal());
		comanda.setDescuento(importes.descuento());
		comanda.setTotal(importes.total());
	}

	private void registrar(Comanda comanda, EstadoComanda anterior, EstadoComanda nuevo, String descripcion,
			Usuario usuario) {
		HistorialComanda h = new HistorialComanda();
		h.setComanda(comanda);
		h.setEstadoAnterior(anterior);
		h.setEstadoNuevo(nuevo);
		h.setDescripcion(descripcion);
		h.setUsuario(usuario);
		historial.save(h);
	}

	private ComandaEventoDatos datos(Comanda c, EstadoComanda anterior, List<ItemAgregado> items) {
		return new ComandaEventoDatos(c.getId(), c.getMesa().getId(), c.getEstado().name(),
				anterior == null ? null : anterior.name(), c.getTotal(), items);
	}

	private ItemAgregado aItem(ItemSolicitado i) {
		return new ItemAgregado(i.productoId(), i.cantidad(), i.observaciones());
	}

	private static EntityNotFoundException noExiste(String que, Long id) {
		return new EntityNotFoundException(que + " " + id + " no existe");
	}

}
