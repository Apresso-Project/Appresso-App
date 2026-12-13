package com.appresso.backend.fidelizacion;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.comandas.Comanda;
import com.appresso.backend.usuarios.Usuario;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

/**
 * Acumulación de puntos de fidelidad (RF-52, HU 7.2.1): cada pago confirmado de una comanda
 * vinculada a un cliente le suma exactamente 1 punto.
 *
 * <ul>
 * <li>Solo lo llama el registro del pago, dentro de su transacción: si el pago no se guarda, el
 * punto tampoco. Una comanda sin pago (o cancelada) nunca suma.</li>
 * <li>Un reintento del mismo pago no llega aquí ({@code PagoService} lo responde antes), y la
 * comanda solo admite un pago: no hay forma de sumar dos veces por la misma comanda.</li>
 * <li>El cliente se bloquea antes de sumar: dos pagos simultáneos de comandas distintas del mismo
 * cliente suman 2, no 1.</li>
 * <li>Un cliente que suprimió sus datos (Ley 1581) ya no acumula.</li>
 * </ul>
 */
@Service
public class PuntosService {

	/** Lo que suma un pago confirmado (RF-52). */
	public static final int PUNTOS_POR_PAGO = 1;

	private final RegistroAuditoriaRepository auditoria;

	@PersistenceContext
	private EntityManager em;

	public PuntosService(RegistroAuditoriaRepository auditoria) {
		this.auditoria = auditoria;
	}

	/**
	 * Suma el punto del pago de {@code comanda}. Devuelve el cliente con el saldo nuevo, o vacío si
	 * la comanda no tiene cliente (o este suprimió sus datos).
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<Cliente> sumarPorPago(Comanda comanda, Usuario actor) {
		Cliente vinculado = comanda.getCliente();
		if (vinculado == null) {
			return Optional.empty();
		}
		Cliente cliente = em.find(Cliente.class, vinculado.getId());
		if (cliente == null) {
			return Optional.empty();
		}
		// Bloquea la fila y relee el saldo de la base (SELECT ... FOR UPDATE): aunque el cliente ya
		// estuviera cargado en esta transacción, se suma sobre el valor vigente y no sobre uno viejo.
		em.refresh(cliente, LockModeType.PESSIMISTIC_WRITE);
		if (!cliente.isAceptoTratamientoDatos()) {
			return Optional.empty();
		}
		int anterior = cliente.getPuntos();
		cliente.setPuntos(Math.addExact(anterior, PUNTOS_POR_PAGO));

		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(actor);
		r.setTipoOperacion("PUNTOS_SUMADOS");
		r.setEntidad("Cliente");
		r.setEntidadId(cliente.getId());
		r.setDetalle("Pago de la comanda " + comanda.getId() + ": " + anterior + " → " + cliente.getPuntos() + " puntos");
		auditoria.save(r);
		return Optional.of(cliente);
	}

}
