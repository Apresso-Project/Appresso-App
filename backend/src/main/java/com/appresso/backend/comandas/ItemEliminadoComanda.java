package com.appresso.backend.comandas;

import java.time.Instant;

import com.appresso.backend.inventario.Producto;
import com.appresso.backend.usuarios.Usuario;
import jakarta.persistence.*;

/**
 * Constancia de un producto quitado de una comanda que Cocina ya veía (4.2.2, RF-21). La línea
 * original se borra de la comanda (no cuenta en el total); esta fila solo sirve para que la pantalla
 * de cocina la muestre marcada como «Eliminado» y no la prepare.
 */
@Entity
@Table(name = "items_eliminados_comanda")
public class ItemEliminadoComanda {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "comanda_id", nullable = false)
	private Comanda comanda;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "producto_id", nullable = false)
	private Producto producto;

	@Column(nullable = false)
	private int cantidad;

	@Column(length = 100)
	private String observaciones;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "usuario_id", nullable = false)
	private Usuario usuario;

	@Column(nullable = false)
	private Instant fecha;

	protected ItemEliminadoComanda() {
	}

	/** Copia el producto, la cantidad y las observaciones de la línea que se quitó. */
	static ItemEliminadoComanda de(DetalleComanda detalle, Usuario usuario, Instant fecha) {
		ItemEliminadoComanda item = new ItemEliminadoComanda();
		item.comanda = detalle.getComanda();
		item.producto = detalle.getProducto();
		item.cantidad = detalle.getCantidad();
		item.observaciones = detalle.getObservaciones();
		item.usuario = usuario;
		item.fecha = fecha;
		return item;
	}

	public Long getId() {
		return id;
	}

	public Comanda getComanda() {
		return comanda;
	}

	public Producto getProducto() {
		return producto;
	}

	public int getCantidad() {
		return cantidad;
	}

	public String getObservaciones() {
		return observaciones;
	}

	public Usuario getUsuario() {
		return usuario;
	}

	public Instant getFecha() {
		return fecha;
	}

}
