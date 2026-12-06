package com.appresso.app.ui.caja

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.caja.CajaRepository
import com.appresso.app.data.caja.IntentoMovimiento
import com.appresso.app.data.caja.MovimientoCaja
import com.appresso.app.data.caja.MovimientoPendiente
import com.appresso.app.data.caja.TipoMovimiento
import com.appresso.app.data.catalogo.ResultadoCatalogo
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CampoMovimiento { VALOR, FECHA, CONCEPTO }

/** Problema de un campo. El ViewModel no conoce textos: la pantalla los traduce. */
sealed interface ErrorCampoMovimiento {
    data object Obligatorio : ErrorCampoMovimiento
    data object ValorInvalido : ErrorCampoMovimiento
    data object ValorNoPositivo : ErrorCampoMovimiento
    data object FechaFutura : ErrorCampoMovimiento
    data object ConceptoLargo : ErrorCampoMovimiento

    /** Lo rechazó el servidor (p. ej. el retiro supera el efectivo); el mensaje se muestra tal cual. */
    data class Servidor(val mensaje: String) : ErrorCampoMovimiento
}

/** Problema que no es de un campo. */
sealed interface ErrorMovimiento {
    /** No se sabe si se registró: reintentar es seguro (mismo identificador). */
    data object SinConexion : ErrorMovimiento

    /** Igual que [SinConexion]: reintentar es seguro. */
    data object ErrorDelServidor : ErrorMovimiento

    data object ErrorAlmacen : ErrorMovimiento

    /** El servidor lo rechazó y no se registró. */
    data class Rechazado(val mensajeServidor: String?) : ErrorMovimiento
}

data class MovimientoUiState(
    val tipo: TipoMovimiento,
    /** Día del ingreso. El retiro no la usa: su fecha la pone el servidor. */
    val fecha: LocalDate,
    val valor: String = "",
    val concepto: String = "",
    val errores: Map<CampoMovimiento, ErrorCampoMovimiento> = emptyMap(),
    /** El valor que se pregunta antes de enviar; null si no se está preguntando. */
    val valorPorConfirmar: BigDecimal? = null,
    val enviando: Boolean = false,
    /** Hay un envío sin respuesta clara: solo se puede reintentar, con los mismos datos. */
    val pendiente: Boolean = false,
    val error: ErrorMovimiento? = null,
    val registrado: MovimientoCaja? = null,
) {
    val editable: Boolean get() = !enviando && !pendiente && registrado == null
}

/**
 * Formulario de un ingreso o un retiro directo de efectivo (6.3.1), o de la solicitud de retiro del
 * cajero (6.3.2, donde el «concepto» es el motivo). Valida cada campo antes de enviar y ubica en su
 * campo los errores que devuelve el servidor.
 *
 * Persiste el intento de la cuenta antes de enviarlo. El mismo administrador puede recuperar
 * los datos y el identificador después de reiniciar la app o volver a iniciar sesión.
 */
class MovimientoViewModel(
    private val tipo: TipoMovimiento,
    private val repositorio: CajaRepository,
    private val almacen: MovimientoPendiente,
    private val guardado: SavedStateHandle = SavedStateHandle(),
    private val reloj: Clock = Clock.systemDefaultZone(),
    private val nuevoIdentificador: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private var intento: IntentoMovimiento? = null
    private var cargaFallida = false
    private val _estado = MutableStateFlow(vacio())
    val estado: StateFlow<MovimientoUiState> = _estado.asStateFlow()

    init {
        cargarPendiente()
    }

    private fun vacio() = MovimientoUiState(tipo = tipo, fecha = LocalDate.now(reloj))

    /** Al entrar al formulario: empieza en blanco, salvo que quede un envío por resolver. */
    fun abrir() = _estado.update { if (it.enviando || it.pendiente || cargaFallida) it else vacio() }

    private fun cargarPendiente() {
        _estado.update { it.copy(enviando = true) }
        viewModelScope.launch {
            try {
                // Recupera también un intento que una versión anterior dejó en el estado de la sesión.
                val anterior = guardado.get<Array<String>>(CLAVE_INTENTO)?.let {
                    IntentoMovimiento(it[0], it[1], it[2], it[3])
                }
                val pendiente = if (anterior == null) almacen.leer() else almacen.conservar(anterior)
                guardado.remove<Array<String>>(CLAVE_INTENTO)
                cargaFallida = false
                if (pendiente == null) _estado.value = vacio() else mostrarPendiente(pendiente)
            } catch (e: Exception) {
                cargaFallida = true
                errorAlmacen(e)
            }
        }
    }

    private fun mostrarPendiente(pendiente: IntentoMovimiento) {
        intento = pendiente
        _estado.value = MovimientoUiState(
            tipo = tipo,
            fecha = Instant.parse(pendiente.fecha).atZone(reloj.zone).toLocalDate(),
            valor = pendiente.valor,
            concepto = pendiente.concepto,
            pendiente = true,
        )
    }

    private fun errorAlmacen(error: Exception) {
        if (error is CancellationException) throw error
        _estado.update { it.copy(enviando = false, pendiente = true, error = ErrorMovimiento.ErrorAlmacen) }
    }

    fun onValorChange(valor: String) = editar(CampoMovimiento.VALOR) { it.copy(valor = valor) }

    fun onFechaChange(fecha: LocalDate) = editar(CampoMovimiento.FECHA) { it.copy(fecha = fecha) }

    fun onConceptoChange(concepto: String) = editar(CampoMovimiento.CONCEPTO) { it.copy(concepto = concepto) }

    /** Cambiar un campo borra solo su error. */
    private fun editar(campo: CampoMovimiento, cambio: (MovimientoUiState) -> MovimientoUiState) = _estado.update {
        if (it.editable) cambio(it).copy(errores = it.errores - campo, error = null) else it
    }

    /** Valida todos los campos a la vez. Si están bien, pregunta antes de enviar. */
    fun registrar() {
        val actual = _estado.value
        if (actual.enviando || actual.registrado != null) return
        if (cargaFallida) {
            cargarPendiente()
            return
        }
        val pendiente = intento
        if (pendiente != null) {
            enviar(pendiente)
            return
        }
        val errores = validar(actual)
        _estado.value = actual.copy(
            errores = errores,
            error = null,
            valorPorConfirmar = if (errores.isEmpty()) leerValor(actual.valor) else null,
        )
    }

    fun cancelarConfirmacion() = _estado.update { it.copy(valorPorConfirmar = null) }

    /** Envía lo que se preguntó. Ignora una doble pulsación. */
    fun confirmar() {
        val actual = _estado.value
        val valor = actual.valorPorConfirmar ?: return
        // El día elegido con la hora actual: para hoy es «ahora» y un día anterior nunca queda futuro.
        val fecha = actual.fecha.atTime(LocalTime.now(reloj)).atZone(reloj.zone).toInstant()
        val nuevo = IntentoMovimiento(nuevoIdentificador(), valor.toPlainString(), fecha.toString(), actual.concepto.trim())
        intento = nuevo
        enviar(nuevo)
    }

    private fun enviar(envio: IntentoMovimiento) {
        _estado.update { it.copy(valorPorConfirmar = null, enviando = true, error = null) }
        viewModelScope.launch {
            try {
                val conservado = almacen.conservar(envio)
                if (conservado != envio) {
                    mostrarPendiente(conservado)
                    return@launch
                }
            } catch (e: Exception) {
                errorAlmacen(e)
                return@launch
            }
            val valor = BigDecimal(envio.valor)
            val r = when (tipo) {
                TipoMovimiento.INGRESO ->
                    repositorio.registrarIngreso(valor, Instant.parse(envio.fecha), envio.concepto, envio.id)
                TipoMovimiento.RETIRO -> repositorio.registrarRetiro(valor, envio.concepto, envio.id)
                TipoMovimiento.SOLICITUD_RETIRO -> repositorio.solicitarRetiro(valor, envio.concepto, envio.id)
            }
            val incierto = r == ResultadoCatalogo.SinConexion || r == ResultadoCatalogo.ErrorDelServidor ||
                r == ResultadoCatalogo.SesionInvalida
            if (!incierto) {
                try {
                    almacen.resolver(envio.id)
                } catch (e: Exception) {
                    errorAlmacen(e)
                    return@launch
                }
                intento = null
            }
            _estado.update { it.aplicar(r).copy(enviando = false, pendiente = incierto) }
        }
    }

    /** Un 401 no muestra nada: el cliente HTTP ya cerró la sesión y la app vuelve al login. */
    private fun MovimientoUiState.aplicar(r: ResultadoCatalogo<MovimientoCaja>): MovimientoUiState = when (r) {
        is ResultadoCatalogo.Exito -> copy(registrado = r.valor)
        is ResultadoCatalogo.DatosInvalidos -> rechazar(r.mensaje, r.campos)
        is ResultadoCatalogo.Conflicto -> rechazar(r.mensaje, r.campos)
        is ResultadoCatalogo.SinPermiso -> rechazar(r.mensaje)
        ResultadoCatalogo.NoEncontrado -> rechazar(null)
        ResultadoCatalogo.SesionInvalida -> this
        ResultadoCatalogo.SinConexion -> copy(error = ErrorMovimiento.SinConexion)
        ResultadoCatalogo.ErrorDelServidor -> copy(error = ErrorMovimiento.ErrorDelServidor)
    }

    /** Pone cada error en su campo. Solo si ninguno es de un campo visible usa el mensaje general. */
    private fun MovimientoUiState.rechazar(
        mensaje: String?,
        campos: Map<String, String> = emptyMap(),
    ): MovimientoUiState {
        val porCampo = campos.mapNotNull { (nombre, texto) ->
            campoDe(nombre)?.let { it to ErrorCampoMovimiento.Servidor(texto) }
        }.toMap()
        return copy(errores = porCampo, error = if (porCampo.isEmpty()) ErrorMovimiento.Rechazado(mensaje) else null)
    }

    private fun campoDe(nombre: String): CampoMovimiento? = when (nombre) {
        "valor" -> CampoMovimiento.VALOR
        "fecha" -> CampoMovimiento.FECHA.takeIf { tipo == TipoMovimiento.INGRESO }
        "concepto", "motivo" -> CampoMovimiento.CONCEPTO
        else -> null
    }

    /** Las mismas reglas del servidor (docs/api-pagos.md). */
    private fun validar(f: MovimientoUiState): Map<CampoMovimiento, ErrorCampoMovimiento> = buildMap {
        val valor = leerValor(f.valor)
        when {
            f.valor.isBlank() -> put(CampoMovimiento.VALOR, ErrorCampoMovimiento.Obligatorio)
            valor == null -> put(CampoMovimiento.VALOR, ErrorCampoMovimiento.ValorInvalido)
            valor.signum() <= 0 -> put(CampoMovimiento.VALOR, ErrorCampoMovimiento.ValorNoPositivo)
        }
        if (tipo == TipoMovimiento.INGRESO && f.fecha.isAfter(LocalDate.now(reloj))) {
            put(CampoMovimiento.FECHA, ErrorCampoMovimiento.FechaFutura)
        }
        val concepto = f.concepto.trim()
        when {
            concepto.isEmpty() -> put(CampoMovimiento.CONCEPTO, ErrorCampoMovimiento.Obligatorio)
            concepto.length > MAX_CONCEPTO -> put(CampoMovimiento.CONCEPTO, ErrorCampoMovimiento.ConceptoLargo)
        }
    }

    companion object {
        const val MAX_CONCEPTO = 255
        private const val CLAVE_INTENTO = "intentoMovimiento"

        // Sin separador de miles: «50.000» se rechaza en vez de leerse como 50.
        private val VALOR = Regex("""-?\d{1,12}([.,]\d{1,2})?""")

        private fun leerValor(texto: String): BigDecimal? =
            texto.trim().takeIf(VALOR::matches)?.let { BigDecimal(it.replace(',', '.')) }

        fun factory(
            tipo: TipoMovimiento,
            repositorio: CajaRepository,
            almacen: MovimientoPendiente,
        ): ViewModelProvider.Factory =
            viewModelFactory { initializer { MovimientoViewModel(tipo, repositorio, almacen, createSavedStateHandle()) } }
    }
}
