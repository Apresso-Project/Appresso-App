package com.appresso.backend.caja;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.appresso.backend.auditoria.RegistroAuditoria;
import com.appresso.backend.auditoria.RegistroAuditoriaRepository;
import com.appresso.backend.usuarios.Usuario;
import com.appresso.backend.usuarios.UsuarioRepository;

import jakarta.persistence.EntityNotFoundException;

/**
 * QR de pago por transferencia del establecimiento (6.2.1, RF-40).
 *
 * <p>Mostrar el QR no crea ningún registro: el pago existe solo cuando mesero, cajero o administrador
 * lo confirman con {@code POST /api/pagos/transferencia} ({@link PagoService}).</p>
 */
@Service
public class QrPagoService {

	private final ConfiguracionEstablecimientoRepository configuraciones;
	private final UsuarioRepository usuarios;
	private final RegistroAuditoriaRepository auditoria;

	public QrPagoService(ConfiguracionEstablecimientoRepository configuraciones, UsuarioRepository usuarios,
			RegistroAuditoriaRepository auditoria) {
		this.configuraciones = configuraciones;
		this.usuarios = usuarios;
		this.auditoria = auditoria;
	}

	@Transactional(readOnly = true)
	public QrPagoRespuesta consultar() {
		return QrPagoRespuesta.de(configuraciones.findFirstByOrderByIdAsc().orElse(null));
	}

	/** Registra o reemplaza el QR (una sola fila de configuración) y lo deja en la auditoría. */
	@Transactional
	public QrPagoRespuesta configurar(String nombre, String qrPagoUrl, Long actorId) {
		Usuario actor = usuarios.findById(actorId)
				.orElseThrow(() -> new EntityNotFoundException("Usuario " + actorId + " no existe"));
		String nombreLimpio = nombre.trim();
		ConfiguracionEstablecimiento configuracion = configuraciones.findTopByOrderByIdAsc().orElseGet(() -> {
			configuraciones.inicializar(nombreLimpio);
			return configuraciones.findTopByOrderByIdAsc().orElseThrow();
		});
		configuracion.setNombre(nombreLimpio);
		configuracion.setQrPagoUrl(qrPagoUrl.trim());
		ConfiguracionEstablecimiento guardada = configuraciones.save(configuracion);

		RegistroAuditoria r = new RegistroAuditoria();
		r.setUsuario(actor);
		r.setTipoOperacion("QR_PAGO_CONFIGURADO");
		r.setEntidad("ConfiguracionEstablecimiento");
		r.setEntidadId(guardada.getId());
		r.setDetalle("QR de pago por transferencia: " + guardada.getQrPagoUrl());
		auditoria.save(r);
		return QrPagoRespuesta.de(guardada);
	}

}
