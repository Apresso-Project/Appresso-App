package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.appresso.backend.usuarios.Usuario;
import jakarta.persistence.*;

/**
 * Solicitud de retiro de un cajero (RF-34, RF-36). Mientras está {@code PENDIENTE} no toca el saldo:
 * el efectivo solo baja cuando el administrador la aprueba, con un {@link MovimientoCaja} de tipo
 * {@code RETIRO} ligado a ella. Una solicitud resuelta (aprobada o rechazada) ya no cambia.
 */
@Entity
@Table(name = "solicitudes_retiro")
public class SolicitudRetiro {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "cajero_id", nullable = false)
	private Usuario cajero;

	@Column(nullable = false, precision = 14, scale = 2)
	private BigDecimal valor;

	@Column(nullable = false, length = 255)
	private String motivo;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private EstadoSolicitudRetiro estado = EstadoSolicitudRetiro.PENDIENTE;

	@Column(nullable = false, updatable = false)
	private Instant fechaSolicitud = Instant.now();

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "resuelta_por_id")
	private Usuario resueltaPor;

	private Instant fechaResolucion;

	/** Intento del cajero que la creó (RNF-11): un reenvío con el mismo valor no crea otra solicitud. */
	@Column(unique = true)
	private UUID identificadorOperacion;

	public Long getId() {
		return id;
	}

	public Usuario getCajero() {
		return cajero;
	}

	public void setCajero(Usuario cajero) {
		this.cajero = cajero;
	}

	public BigDecimal getValor() {
		return valor;
	}

	public void setValor(BigDecimal valor) {
		this.valor = valor;
	}

	public String getMotivo() {
		return motivo;
	}

	public void setMotivo(String motivo) {
		this.motivo = motivo;
	}

	public EstadoSolicitudRetiro getEstado() {
		return estado;
	}

	public void setEstado(EstadoSolicitudRetiro estado) {
		this.estado = estado;
	}

	public Instant getFechaSolicitud() {
		return fechaSolicitud;
	}

	public void setFechaSolicitud(Instant fechaSolicitud) {
		this.fechaSolicitud = fechaSolicitud;
	}

	public Usuario getResueltaPor() {
		return resueltaPor;
	}

	public void setResueltaPor(Usuario resueltaPor) {
		this.resueltaPor = resueltaPor;
	}

	public Instant getFechaResolucion() {
		return fechaResolucion;
	}

	public void setFechaResolucion(Instant fechaResolucion) {
		this.fechaResolucion = fechaResolucion;
	}

	public UUID getIdentificadorOperacion() {
		return identificadorOperacion;
	}

	public void setIdentificadorOperacion(UUID identificadorOperacion) {
		this.identificadorOperacion = identificadorOperacion;
	}

	/** ¿Ya fue aprobada o rechazada? */
	public boolean resuelta() {
		return estado != EstadoSolicitudRetiro.PENDIENTE;
	}

}
