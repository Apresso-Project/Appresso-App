package com.appresso.app.ui.pagos

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.comandas.Comanda
import com.appresso.app.data.comandas.EstadoComanda
import com.appresso.app.data.pagos.MedioPago
import com.appresso.app.data.pagos.PagoConfirmado
import com.appresso.app.data.pagos.PagosRepository
import com.appresso.app.data.pagos.QrPagoRepository
import com.appresso.app.data.pagos.ResultadoQr
import com.appresso.app.data.pagos.ResultadoPago
import com.appresso.app.permisos.Accion
import com.appresso.app.permisos.puede
import java.math.BigDecimal
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Problema al confirmar el pago. El ViewModel no conoce textos: la pantalla los traduce. */
sealed interface ErrorPago {
    /** No se sabe si el pago llegó al servidor: volver a confirmar es seguro (mismo identificador). */
    data object SinConexion : ErrorPago

    /** Igual que [SinConexion]: volver a confirmar es seguro. */
    data object ErrorDelServidor : ErrorPago

    data object NoEncontrada : ErrorPago

    data class SinPermiso(val mensajeServidor: String?) : ErrorPago

    /** La comanda ya fue pagada, fue cancelada o aún no está lista; el mensaje es del servidor. */
    data class Conflicto(val mensajeServidor: String?) : ErrorPago

    data class DatosInvalidos(val mensajeServidor: String?) : ErrorPago
}

/** Por qué no se pudo mostrar el QR de transferencia. La pantalla pone los textos. */
enum class ErrorQr { SIN_CONEXION, IMAGEN_NO_DISPONIBLE, SIN_PERMISO, ERROR_DEL_SERVIDOR }

/** QR del establecimiento para pagar por transferencia (6.2.1). Verlo no registra ningún pago. */
sealed interface EstadoQr {
    data object NoSolicitado : EstadoQr

    data object Cargando : EstadoQr

    /** [imagen] son los bytes de la imagen; la pantalla la decodifica. */
    class Listo(val nombreEstablecimiento: String?, val imagen: ByteArray) : EstadoQr

    /** El administrador aún no registró el QR: la pantalla lo avisa. */
    data object NoConfigurado : EstadoQr

    data class Error(val motivo: ErrorQr) : EstadoQr
}

data class PagoUiState(
    val comandaId: Long,
    val comanda: Comanda? = null,
    val cargandoComanda: Boolean = false,
    val totalPendiente: BigDecimal? = null,
    /** Los medios que el rol puede confirmar: el mesero solo ve transferencia (RF-29, RF-30). */
    val medios: List<MedioPago> = emptyList(),
    val medio: MedioPago? = null,
    /** true mientras se muestra la pregunta «¿confirmar el pago?». */
    val confirmando: Boolean = false,
    val procesando: Boolean = false,
    val error: ErrorPago? = null,
    /** El pago registrado; cuando existe, la comanda ya quedó cerrada. */
    val pagado: PagoConfirmado? = null,
    /** true si el servidor respondió que ese pago ya estaba registrado (un reintento). */
    val yaEstabaRegistrado: Boolean = false,
    val qr: EstadoQr = EstadoQr.NoSolicitado,
) {
    val mesa: String? get() = comanda?.mesaNombre
    val total: BigDecimal? get() = totalPendiente ?: comanda?.total
    val disponibleParaCobrar: Boolean get() = comanda?.estado == EstadoComanda.LISTA && comanda.total.signum() > 0
    val puedeElegirMedio: Boolean get() =
        disponibleParaCobrar && !cargandoComanda && !procesando && !confirmando && totalPendiente == null
    val puedeConfirmar: Boolean
        get() = medio != null && !procesando && !cargandoComanda && pagado == null &&
            (totalPendiente != null || disponibleParaCobrar)

    /**
     * El QR se muestra al elegir transferencia mientras la comanda está por cobrar (o queda un
     * intento por verificar). Tras registrar el pago ya no se muestra.
     */
    val mostrarQr: Boolean get() =
        pagado == null && medio == MedioPago.TRANSFERENCIA && (disponibleParaCobrar || totalPendiente != null)
}

/**
 * Pantalla de confirmación de pago (6.1.1): elegir el medio y confirmar. Qué medios se ofrecen
 * depende del rol; el backend vuelve a validarlo (403).
 *
 * Conserva el medio, el importe revisado y el identificador mientras el resultado sea incierto.
 *
 * Con transferencia carga el QR del establecimiento ([qrRepositorio], 6.2.1) para que el cliente lo
 * escanee. La confirmación manual tras revisar el comprobante es la misma de 6.1.1: el QR no crea
 * ningún pago ni cambia el saldo.
 */
class PagoViewModel(
    comandaId: Long,
    rol: Rol,
    private val repositorio: PagosRepository,
    private val consultarComanda: suspend (Long) -> ResultadoCatalogo<Comanda>,
    private val guardado: SavedStateHandle = SavedStateHandle(),
    private val nuevoIdentificador: () -> String = { UUID.randomUUID().toString() },
    private val qrRepositorio: QrPagoRepository? = null,
) : ViewModel() {

    private data class Intento(val id: String, val medio: MedioPago, val total: BigDecimal)

    private var intento: Intento? = guardado.get<Array<String>>("intentoPago")?.let {
        Intento(it[0], MedioPago.valueOf(it[1]), BigDecimal(it[2]))
    }

    private val _estado = MutableStateFlow(
        run {
            val medios = buildList {
                if (puede(rol, Accion.COBRAR_EFECTIVO)) add(MedioPago.EFECTIVO)
                if (puede(rol, Accion.CONFIRMAR_TRANSFERENCIA)) add(MedioPago.TRANSFERENCIA)
            }
            PagoUiState(
                comandaId = comandaId,
                medios = medios,
                // Si el rol solo tiene una opción (el mesero), ya viene elegida.
                medio = if (intento == null) medios.singleOrNull() else intento?.medio?.takeIf { it in medios },
                totalPendiente = intento?.total,
            )
        },
    )
    val estado: StateFlow<PagoUiState> = _estado.asStateFlow()

    fun cargarComanda() {
        cargarQrSiHaceFalta()
        if (_estado.value.cargandoComanda || _estado.value.procesando || _estado.value.pagado != null) return
        _estado.update { it.copy(cargandoComanda = true, error = null) }
        viewModelScope.launch { recargarComanda() }
    }

    private suspend fun recargarComanda(errorPago: ErrorPago? = null) {
        val resultado = consultarComanda(_estado.value.comandaId)
        _estado.update {
            val comanda = (resultado as? ResultadoCatalogo.Exito)?.valor
            val errorCarga = when (resultado) {
                is ResultadoCatalogo.Exito, ResultadoCatalogo.SesionInvalida -> null
                ResultadoCatalogo.NoEncontrado -> ErrorPago.NoEncontrada
                ResultadoCatalogo.SinConexion -> ErrorPago.SinConexion
                is ResultadoCatalogo.SinPermiso -> ErrorPago.SinPermiso(resultado.mensaje)
                else -> ErrorPago.ErrorDelServidor
            }
            it.copy(
                comanda = comanda,
                cargandoComanda = false,
                confirmando = it.confirmando && comanda?.estado == EstadoComanda.LISTA &&
                    it.total?.compareTo(comanda.total) == 0,
                error = errorPago ?: errorCarga,
            )
        }
    }

    fun seleccionarMedio(medio: MedioPago) {
        _estado.update {
            if (medio !in it.medios || !it.puedeElegirMedio || it.pagado != null) it else it.copy(medio = medio)
        }
        cargarQrSiHaceFalta()
    }

    /** Vuelve a pedir el QR (p. ej. tras «Sin conexión» o después de que el administrador lo configure). */
    fun reintentarQr() {
        if (_estado.value.qr != EstadoQr.Cargando) cargarQr()
    }

    /** Pide el QR la primera vez que la transferencia queda elegida. */
    private fun cargarQrSiHaceFalta() {
        val actual = _estado.value
        if (actual.medio == MedioPago.TRANSFERENCIA && actual.pagado == null && actual.qr == EstadoQr.NoSolicitado) {
            cargarQr()
        }
    }

    private fun cargarQr() {
        val repositorio = qrRepositorio ?: return
        _estado.update { it.copy(qr = EstadoQr.Cargando) }
        viewModelScope.launch {
            val qr = when (val r = repositorio.consultar()) {
                is ResultadoQr.Disponible -> EstadoQr.Listo(r.nombreEstablecimiento, r.imagen)
                ResultadoQr.NoConfigurado -> EstadoQr.NoConfigurado
                ResultadoQr.ImagenNoDisponible -> EstadoQr.Error(ErrorQr.IMAGEN_NO_DISPONIBLE)
                ResultadoQr.SinConexion -> EstadoQr.Error(ErrorQr.SIN_CONEXION)
                is ResultadoQr.SinPermiso -> EstadoQr.Error(ErrorQr.SIN_PERMISO)
                ResultadoQr.ErrorDelServidor -> EstadoQr.Error(ErrorQr.ERROR_DEL_SERVIDOR)
                // El cliente HTTP ya cerró la sesión y la app vuelve al login.
                ResultadoQr.SesionInvalida -> EstadoQr.NoSolicitado
            }
            _estado.update { it.copy(qr = qr) }
        }
    }

    /** Abre la pregunta de confirmación. Sin medio elegido no hace nada. */
    fun pedirConfirmacion() = _estado.update {
        if (!it.puedeConfirmar) it else it.copy(confirmando = true)
    }

    fun cancelarConfirmacion() = _estado.update { it.copy(confirmando = false) }

    fun descartarError() = _estado.update { it.copy(error = null) }

    /** Envía el pago. Ignora la llamada si ya hay una en curso (doble pulsación) o ya está pagado. */
    fun confirmar() {
        val actual = _estado.value
        if (!actual.puedeConfirmar) return
        val pendiente = intento ?: Intento(nuevoIdentificador(), checkNotNull(actual.medio), checkNotNull(actual.total))
        intento = pendiente
        guardado["intentoPago"] = arrayOf(pendiente.id, pendiente.medio.name, pendiente.total.toPlainString())
        _estado.update { it.copy(confirmando = false, procesando = true, error = null) }
        viewModelScope.launch {
            val r = repositorio.confirmar(actual.comandaId, pendiente.medio, pendiente.id, pendiente.total)
            val incierto = r == ResultadoPago.SinConexion || r == ResultadoPago.ErrorDelServidor ||
                r == ResultadoPago.SesionInvalida
            if (!incierto) {
                intento = null
                guardado.remove<Array<String>>("intentoPago")
            }
            _estado.update {
                it.aplicar(r).copy(totalPendiente = intento?.total, cargandoComanda = r is ResultadoPago.Conflicto)
            }
            if (r is ResultadoPago.Conflicto) recargarComanda(ErrorPago.Conflicto(r.mensaje))
        }
    }

    /**
     * Un 401 no muestra nada: el cliente HTTP ya cerró la sesión y la app vuelve al login.
     * La falta de conexión sí se muestra aquí (aunque el cliente la avise): hay que decir que
     * volver a confirmar es seguro.
     */
    private fun PagoUiState.aplicar(r: ResultadoPago): PagoUiState = when (r) {
        is ResultadoPago.Exito -> copy(
            procesando = false,
            pagado = r.pago,
            yaEstabaRegistrado = r.repetido,
        )
        is ResultadoPago.DatosInvalidos -> falla(ErrorPago.DatosInvalidos(r.mensaje))
        is ResultadoPago.Conflicto -> falla(ErrorPago.Conflicto(r.mensaje))
        ResultadoPago.SesionInvalida -> copy(procesando = false)
        is ResultadoPago.SinPermiso -> falla(ErrorPago.SinPermiso(r.mensaje))
        ResultadoPago.NoEncontrada -> falla(ErrorPago.NoEncontrada)
        ResultadoPago.SinConexion -> falla(ErrorPago.SinConexion)
        ResultadoPago.ErrorDelServidor -> falla(ErrorPago.ErrorDelServidor)
    }

    private fun PagoUiState.falla(error: ErrorPago) = copy(procesando = false, error = error)

    companion object {
        fun factory(
            comandaId: Long,
            rol: Rol,
            repositorio: PagosRepository,
            consultarComanda: suspend (Long) -> ResultadoCatalogo<Comanda>,
            qrRepositorio: QrPagoRepository? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                PagoViewModel(
                    comandaId, rol, repositorio, consultarComanda, createSavedStateHandle(),
                    qrRepositorio = qrRepositorio,
                )
            }
        }
    }
}
