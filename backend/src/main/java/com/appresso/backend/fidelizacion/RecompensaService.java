package com.appresso.backend.fidelizacion;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.inventario.Producto;
import com.appresso.backend.inventario.ProductoRepository;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * Niveles de recompensa (RF-54, RF-60, 7.2.1): el administrador define qué se gana, desde cuántos
 * puntos ({@code puntosMinimos}, el umbral) y cuánto se descuenta al canjearlo ({@code costoPuntos}).
 *
 * <ul>
 * <li>El umbral es único entre los niveles <b>activos</b>: "Ya existe un nivel para este umbral de
 * puntos." (409). Uno desactivado no estorba, pero no se puede reactivar si choca.</li>
 * <li>El costo no puede superar el umbral: quien alcanza el nivel siempre puede canjearlo.</li>
 * <li>Porcentaje entre 1 y 100; descuento en pesos mayor que cero; el producto gratis debe existir
 * y estar activo.</li>
 * <li>"La fecha de fin debe ser posterior a la de inicio." si la vigencia está al revés.</li>
 * <li>Los niveles se aplican de inmediato: la búsqueda de recompensas disponibles lee la base en
 * cada consulta, sin caché.</li>
 * <li>Nunca se borran (los canjes y las comandas apuntan a ellos): se desactivan.</li>
 * </ul>
 */
@Service
public class RecompensaService {

	static final String UMBRAL_REPETIDO = "Ya existe un nivel para este umbral de puntos.";
	static final String FECHAS_AL_REVES = "La fecha de fin debe ser posterior a la de inicio.";

	private static final BigDecimal CIEN = new BigDecimal("100");

	private final RecompensaRepository recompensas;
	private final ProductoRepository productos;
	private final UsuarioRepository usuarios;
	private final RegistroAuditoriaRepository auditoria;
	private final Clock reloj;

	public RecompensaService(RecompensaRepository recompensas, ProductoRepository productos,
			UsuarioRepository usuarios, RegistroAuditoriaRepository auditoria, Clock reloj) {
		this.recompensas = recompensas;
		this.productos = productos;
		this.usuarios = usuarios;
		this.auditoria = auditoria;
		this.reloj = reloj;
	}

	/**
	 * Con {@code todas} (solo administrador): todos los niveles, también los desactivados y vencidos.
	 * Sin él: solo los activos y vigentes hoy, que es lo que el mesero y el cliente pueden usar.
	 */
	@Transactional(readOnly = true)
	public List<RecompensaRespuesta> listar(boolean todas) {
		LocalDate hoy = LocalDate.now(reloj);
		return recompensas.listarNiveles().stream()
				.filter(r -> todas || utilizable(r, hoy))
				.map(RecompensaRespuesta::de)
				.toList();
	}

	@Transactional(readOnly = true)
	public RecompensaRespuesta obtener(Long id, boolean todas) {
		Recompensa r = buscar(id);
		if (!todas && !utilizable(r, LocalDate.now(reloj))) {
			throw noExiste(id);
		}
		return RecompensaRespuesta.de(r);
	}

	@Transactional
	public RecompensaRespuesta crear(RecompensaRequest solicitud, Long actorId) {
		Recompensa r = new Recompensa();
		aplicar(r, solicitud, null);
		recompensas.save(r);
		auditar(actorId, "RECOMPENSA_CREADA", r);
		return RecompensaRespuesta.de(r);
	}

	@Transactional
	public RecompensaRespuesta editar(Long id, RecompensaRequest solicitud, Long actorId) {
		Recompensa r = buscar(id);
		aplicar(r, solicitud, id);
		auditar(actorId, "RECOMPENSA_EDITADA", r);
		return RecompensaRespuesta.de(r);
	}

	/** Idempotente. */
	@Transactional
	public RecompensaRespuesta desactivar(Long id, Long actorId) {
		Recompensa r = buscar(id);
		if (r.isActiva()) {
			r.setActiva(false);
			auditar(actorId, "RECOMPENSA_DESACTIVADA", r);
		}
		return RecompensaRespuesta.de(r);
	}

	/** Idempotente. Si otro nivel activo ya tiene ese umbral, 409. */
	@Transactional
	public RecompensaRespuesta activar(Long id, Long actorId) {
		Recompensa r = buscar(id);
		if (!r.isActiva()) {
			exigirUmbralLibre(r.getPuntosMinimos(), id);
			r.setActiva(true);
			auditar(actorId, "RECOMPENSA_ACTIVADA", r);
		}
		return RecompensaRespuesta.de(r);
	}

	// ------------------------------------------------------------------ reglas

	private void aplicar(Recompensa r, RecompensaRequest s, Long id) {
		TipoRecompensa tipo = s.tipo();
		BigDecimal valor = s.valor();
		switch (tipo) {
			case DESCUENTO_PORCENTAJE -> {
				if (valor.signum() <= 0 || valor.compareTo(CIEN) > 0) {
					throw new RecompensaInvalidaException("valor", "El porcentaje debe estar entre 1 y 100");
				}
			}
			case DESCUENTO_VALOR -> {
				if (valor.signum() <= 0) {
					throw new RecompensaInvalidaException("valor", "El descuento debe ser mayor que cero");
				}
			}
			case PRODUCTO_GRATIS -> {
				if (s.productoGratisId() == null) {
					throw new RecompensaInvalidaException("productoGratisId", "Elige el producto que se regala");
				}
			}
		}
		Producto producto = null;
		if (tipo == TipoRecompensa.PRODUCTO_GRATIS) {
			producto = productos.findById(s.productoGratisId())
					.filter(Producto::isActivo)
					.orElseThrow(() -> new RecompensaInvalidaException("productoGratisId",
							"El producto no existe o está desactivado"));
		}
		if (s.costoPuntos() > s.puntosMinimos()) {
			throw new RecompensaInvalidaException("costoPuntos",
					"El costo en puntos no puede superar los puntos mínimos del nivel");
		}
		if (s.vigenteDesde() != null && s.vigenteHasta() != null && s.vigenteHasta().isBefore(s.vigenteDesde())) {
			throw new RecompensaInvalidaException("vigenteHasta", FECHAS_AL_REVES);
		}
		boolean activa = s.activa() == null || s.activa();
		if (activa) {
			exigirUmbralLibre(s.puntosMinimos(), id);
		}

		r.setNombre(s.nombre().trim());
		r.setDescripcion(s.descripcion() == null || s.descripcion().isBlank() ? null : s.descripcion().trim());
		r.setTipo(tipo);
		r.setValor(tipo == TipoRecompensa.PRODUCTO_GRATIS ? BigDecimal.ZERO.setScale(2) : valor);
		r.setProductoGratis(producto);
		r.setPuntosMinimos(s.puntosMinimos());
		r.setCostoPuntos(s.costoPuntos());
		r.setUsoUnico(Boolean.TRUE.equals(s.usoUnico()));
		r.setActiva(activa);
		r.setVigenteDesde(s.vigenteDesde());
		r.setVigenteHasta(s.vigenteHasta());
	}

	private void exigirUmbralLibre(int puntosMinimos, Long excepto) {
		boolean ocupado = excepto == null ? recompensas.existsByActivaTrueAndPuntosMinimos(puntosMinimos)
				: recompensas.existsByActivaTrueAndPuntosMinimosAndIdNot(puntosMinimos, excepto);
		if (ocupado) {
			throw new ConflictoRecompensaException("puntosMinimos", UMBRAL_REPETIDO);
		}
	}

	private static boolean utilizable(Recompensa r, LocalDate hoy) {
		return r.isActiva() && (r.getVigenteDesde() == null || !r.getVigenteDesde().isAfter(hoy))
				&& (r.getVigenteHasta() == null || !r.getVigenteHasta().isBefore(hoy));
	}

	private Recompensa buscar(Long id) {
		return recompensas.findById(id).orElseThrow(() -> noExiste(id));
	}

	private static EntityNotFoundException noExiste(Long id) {
		return new EntityNotFoundException("La recompensa " + id + " no existe");
	}

	private void auditar(Long actorId, String operacion, Recompensa r) {
		RegistroAuditoria registro = new RegistroAuditoria();
		registro.setUsuario(usuarios.getReferenceById(actorId));
		registro.setTipoOperacion(operacion);
		registro.setEntidad("Recompensa");
		registro.setEntidadId(r.getId());
		registro.setDetalle("'" + r.getNombre() + "': desde " + r.getPuntosMinimos() + " puntos, cuesta "
				+ r.getCostoPuntos() + (r.isActiva() ? "" : " (desactivada)"));
		auditoria.save(registro);
	}

	/** Un dato no es válido (400), con el campo del formulario. */
	public static class RecompensaInvalidaException extends RuntimeException {
		private final String campo;

		public RecompensaInvalidaException(String campo, String mensaje) {
			super(mensaje);
			this.campo = campo;
		}

		public String getCampo() {
			return campo;
		}
	}

	/** Choca con otro nivel (409), p. ej. el umbral repetido. */
	public static class ConflictoRecompensaException extends RuntimeException {
		private final String campo;

		public ConflictoRecompensaException(String campo, String mensaje) {
			super(mensaje);
			this.campo = campo;
		}

		public String getCampo() {
			return campo;
		}
	}

}
