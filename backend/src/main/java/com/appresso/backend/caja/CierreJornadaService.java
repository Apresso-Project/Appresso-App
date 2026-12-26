package com.appresso.backend.caja;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Rol;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Cierre de la jornada de caja (6.5.1, RF-44, RF-45, RF-47). Cerrar la caja y cerrar el día son la
 * misma acción. La hacen el cajero y el administrador; la ruta ya filtra por rol
 * ({@code PoliticaPermisos}) y aquí se vuelve a validar.
 *
 * <p><b>Totales (SCRUM-176).</b> No se guardan mientras la jornada está abierta: se suman del libro
 * de caja, cada medio con sus propios movimientos.</p>
 * <ul>
 * <li>Efectivo: saldo inicial de la jornada + pagos e ingresos − retiros de la jornada.</li>
 * <li>Transferencias: parten del neto de las jornadas anteriores (no se reinician al cerrar) + pagos e
 * ingresos − retiros de la jornada.</li>
 * </ul>
 *
 * <p><b>Base y retiro (SCRUM-178, SCRUM-179).</b> Quien cierra deja una base para la siguiente
 * jornada. El administrador puede además retirar el excedente: queda en el libro como un retiro de
 * efectivo de esta jornada, así los totales del informe coinciden con la suma de los movimientos. El
 * cajero no retira al cerrar: envía una solicitud de retiro (RF-34). La base más el retiro no pueden
 * superar el efectivo disponible.</p>
 *
 * <p>La siguiente jornada parte del efectivo que quedó en caja (el saldo final del informe), como ya
 * hace {@link JornadaActualService}. Si el administrador retira todo lo que sobra, ese saldo es igual a
 * la base. Si cierra el cajero, el excedente sigue en caja hasta que el administrador lo retire o
 * apruebe una solicitud de retiro.</p>
 *
 * <p>Se atiende uno tras otro con los ingresos y retiros manuales ({@link JornadaRepository#bloquearApertura()})
 * y con otro cierre de la misma jornada ({@link JornadaRepository#bloquearPorId(Long)}): el segundo
 * encuentra la jornada cerrada y recibe 409.</p>
 */
@Service
public class CierreJornadaService {

	static final String CONCEPTO_RETIRO = "Retiro del excedente al cerrar la jornada";

	private static final Set<TipoMovimientoCaja> ENTRADAS = EnumSet.of(TipoMovimientoCaja.PAGO,
			TipoMovimientoCaja.INGRESO);
	private static final Set<TipoMovimientoCaja> SALIDAS = EnumSet.of(TipoMovimientoCaja.RETIRO);

	private final JornadaRepository jornadas;
	private final TotalesJornadaRepository totales;
	private final MovimientoCajaRepository movimientos;
	private final InformeCierreRepository informes;
	private final UsuarioRepository usuarios;
	private final RegistroAuditoriaRepository auditoria;
	private final Clock reloj;

	public CierreJornadaService(JornadaRepository jornadas, TotalesJornadaRepository totales,
			MovimientoCajaRepository movimientos, InformeCierreRepository informes, UsuarioRepository usuarios,
			RegistroAuditoriaRepository auditoria, Clock reloj) {
		this.jornadas = jornadas;
		this.totales = totales;
		this.movimientos = movimientos;
		this.informes = informes;
		this.usuarios = usuarios;
		this.auditoria = auditoria;
		this.reloj = reloj;
	}

	/** Totales de la jornada abierta, para revisarlos antes de cerrar. 404 si no hay ninguna abierta. */
	@Transactional(readOnly = true)
	public ResumenJornadaRespuesta resumenActual() {
		Jornada jornada = jornadas.findFirstByEstadoOrderByFechaAperturaDesc(EstadoJornada.ABIERTA)
				.orElseThrow(CierreJornadaException::sinJornadaAbierta);
		TotalesMedio efectivo = efectivoDe(jornada);
		return new ResumenJornadaRespuesta(jornada.getId(), jornada.getFechaApertura(),
				jornada.getAbiertaPor().getNombre(), efectivo, transferenciasDe(jornada), efectivo.saldoFinal(),
				reloj.instant());
	}

	/**
	 * Cierra la jornada (SCRUM-177): guarda la fecha, quién la cerró, la base, el retiro y el informe con
	 * los totales. Todo en una transacción: si algo falla, la jornada sigue abierta y no queda nada.
	 *
	 * @param retiroExcedente {@code null} o 0 si no se retira nada
	 */
	@Transactional
	public CierreJornadaRespuesta cerrar(Long jornadaId, BigDecimal baseSiguienteJornada, BigDecimal retiroExcedente,
			Long actorId) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		if (actor.getRol() != Rol.ADMINISTRADOR && actor.getRol() != Rol.CAJERO) {
			throw new AccessDeniedException("No tienes permiso para realizar esta acción.");
		}
		BigDecimal retiro = retiroExcedente == null ? BigDecimal.ZERO : retiroExcedente;
		boolean conRetiro = retiro.signum() > 0;
		if (conRetiro && actor.getRol() != Rol.ADMINISTRADOR) {
			throw CierreJornadaException.retiroSoloAdministrador();
		}

		jornadas.bloquearApertura();
		Jornada jornada = jornadas.bloquearPorId(jornadaId)
				.orElseThrow(() -> CierreJornadaException.noExiste(jornadaId));
		if (jornada.getEstado() == EstadoJornada.CERRADA) {
			throw CierreJornadaException.yaCerrada();
		}

		BigDecimal disponible = efectivoDe(jornada).saldoFinal();
		if (baseSiguienteJornada.add(retiro).compareTo(disponible) > 0) {
			throw CierreJornadaException.efectivoInsuficiente(conRetiro);
		}

		Instant ahora = reloj.instant();
		if (conRetiro) {
			registrarRetiro(jornada, retiro, actor, ahora);
		}

		// Después del retiro: así el informe es exactamente la suma de los movimientos de la jornada.
		TotalesMedio efectivo = efectivoDe(jornada);
		TotalesMedio transferencias = transferenciasDe(jornada);

		jornada.setEstado(EstadoJornada.CERRADA);
		jornada.setFechaCierre(ahora);
		jornada.setCerradaPor(actor);
		jornada.setBaseSiguienteJornada(baseSiguienteJornada);
		jornada.setRetiroExcedente(retiro);
		jornadas.save(jornada);

		InformeCierre informe = new InformeCierre();
		informe.setJornada(jornada);
		informe.setSaldoInicialEfectivo(efectivo.saldoInicial());
		informe.setIngresosEfectivo(efectivo.ingresos());
		informe.setEgresosEfectivo(efectivo.egresos());
		informe.setBaseReservada(baseSiguienteJornada);
		informe.setSaldoFinalEfectivo(efectivo.saldoFinal());
		informe.setSaldoInicialTransferencias(transferencias.saldoInicial());
		informe.setIngresosTransferencias(transferencias.ingresos());
		informe.setEgresosTransferencias(transferencias.egresos());
		informe.setSaldoFinalTransferencias(transferencias.saldoFinal());
		informe.setCerradaPorNombre(actor.getNombre());
		informe.setFechaGeneracion(ahora);
		informes.save(informe);

		auditar(actor, "JORNADA_CERRADA", "Jornada", jornada.getId(),
				"Cierre de jornada. Efectivo final " + efectivo.saldoFinal() + ", transferencias "
						+ transferencias.saldoFinal() + ", base " + baseSiguienteJornada + ", retiro " + retiro);

		return new CierreJornadaRespuesta(jornada.getId(), jornada.getFechaApertura(), ahora, actor.getId(),
				actor.getNombre(), efectivo, transferencias, disponible, baseSiguienteJornada, retiro,
				efectivo.saldoFinal().subtract(baseSiguienteJornada));
	}

	/** El retiro del excedente es un movimiento más del libro: quien cierra lo registra y lo autoriza. */
	private void registrarRetiro(Jornada jornada, BigDecimal valor, Usuario actor, Instant fecha) {
		MovimientoCaja retiro = new MovimientoCaja();
		retiro.setJornada(jornada);
		retiro.setTipo(TipoMovimientoCaja.RETIRO);
		retiro.setMedio(MedioPago.EFECTIVO);
		retiro.setValor(valor);
		retiro.setConcepto(CONCEPTO_RETIRO);
		retiro.setFecha(fecha);
		retiro.setRegistradoPor(actor);
		retiro.setAutorizadoPor(actor);
		movimientos.save(retiro);
		auditar(actor, "RETIRO_CIERRE_REGISTRADO", "MovimientoCaja", retiro.getId(),
				CONCEPTO_RETIRO + ", valor " + valor);
	}

	private TotalesMedio efectivoDe(Jornada jornada) {
		return TotalesMedio.de(jornada.getSaldoInicialEfectivo(), sumar(jornada, MedioPago.EFECTIVO, ENTRADAS),
				sumar(jornada, MedioPago.EFECTIVO, SALIDAS));
	}

	private TotalesMedio transferenciasDe(Jornada jornada) {
		BigDecimal inicial = cero(totales.netoAntesDe(jornada.getId(), MedioPago.TRANSFERENCIA));
		return TotalesMedio.de(inicial, sumar(jornada, MedioPago.TRANSFERENCIA, ENTRADAS),
				sumar(jornada, MedioPago.TRANSFERENCIA, SALIDAS));
	}

	private BigDecimal sumar(Jornada jornada, MedioPago medio, Set<TipoMovimientoCaja> tipos) {
		return cero(totales.sumar(jornada.getId(), medio, tipos));
	}

	private void auditar(Usuario actor, String operacion, String entidad, Long entidadId, String detalle) {
		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(actor);
		r.setTipoOperacion(operacion);
		r.setEntidad(entidad);
		r.setEntidadId(entidadId);
		r.setDetalle(detalle);
		auditoria.save(r);
	}

	private static BigDecimal cero(BigDecimal valor) {
		return valor == null ? BigDecimal.ZERO : valor;
	}

}
