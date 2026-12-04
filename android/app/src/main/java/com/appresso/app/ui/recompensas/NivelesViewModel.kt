package com.appresso.app.ui.recompensas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.recompensas.DatosNivel
import com.appresso.app.data.recompensas.Nivel
import com.appresso.app.data.recompensas.RecompensasRepository
import com.appresso.app.data.recompensas.TipoRecompensa
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Campos del formulario de nivel. */
enum class CampoNivel { NOMBRE, DESCRIPCION, VALOR, PRODUCTO, PUNTOS_MINIMOS, COSTO_PUNTOS, VIGENTE_DESDE, VIGENTE_HASTA }

/** Problema de un campo; el texto se arma en la pantalla (`textoDe`). */
sealed interface ErrorCampoNivel {
    data object Obligatorio : ErrorCampoNivel
    data class DemasiadoLargo(val maximo: Int) : ErrorCampoNivel
    data object NumeroInvalido : ErrorCampoNivel
    data object PorcentajeFueraDeRango : ErrorCampoNivel
    data object DebeSerMayorQueCero : ErrorCampoNivel
    data class FueraDeRango(val minimo: Int, val maximo: Int) : ErrorCampoNivel
    data object CostoMayorQueUmbral : ErrorCampoNivel
    data object UmbralRepetido : ErrorCampoNivel
    data object FechaInvalida : ErrorCampoNivel
    data object FechasAlReves : ErrorCampoNivel

    /** Texto que envió el servidor (se muestra tal cual). */
    data class Servidor(val mensaje: String) : ErrorCampoNivel
}

/** Problema general de una operación. */
sealed interface ErrorNiveles {
    data object SinConexion : ErrorNiveles
    data object ErrorDelServidor : ErrorNiveles
    data object NoEncontrado : ErrorNiveles
    data class SinPermiso(val mensajeServidor: String?) : ErrorNiveles
    data class DelServidor(val mensaje: String?) : ErrorNiveles
}

/** Un producto que se puede regalar. */
data class OpcionProducto(val id: Long, val nombre: String)

data class FormularioNivelUiState(
    /** null = nivel nuevo. */
    val editando: Nivel? = null,
    val nombre: String = "",
    val descripcion: String = "",
    val tipo: TipoRecompensa = TipoRecompensa.DESCUENTO_PORCENTAJE,
    val valor: String = "",
    val productoId: Long? = null,
    val puntosMinimos: String = "",
    val costoPuntos: String = "",
    val usoUnico: Boolean = false,
    val vigenteDesde: String = "",
    val vigenteHasta: String = "",
    val errores: Map<CampoNivel, ErrorCampoNivel> = emptyMap(),
    val error: ErrorNiveles? = null,
    val guardando: Boolean = false,
)

data class NivelesUiState(
    val niveles: List<Nivel> = emptyList(),
    val cargando: Boolean = false,
    val errorLista: ErrorNiveles? = null,
    val formulario: FormularioNivelUiState? = null,
    val productos: List<OpcionProducto> = emptyList(),
    val cargandoProductos: Boolean = false,
    val errorProductos: Boolean = false,
    /** Nivel con una activación o desactivación en curso. */
    val procesandoId: Long? = null,
    val errorAccion: ErrorNiveles? = null,
)

/**
 * Niveles de recompensa del administrador (SCRUM-159, HU 7.2.1, RF-54): lista con los desactivados,
 * crear y editar con un formulario ("Guardar nivel"), activar y desactivar. Las reglas son las del
 * backend (docs/api-recompensas.md); se revisan aquí para avisar antes de enviar, y el servidor las
 * vuelve a validar. Lo que el servidor rechace se muestra junto al campo.
 *
 * @param cargarProductos productos activos que se pueden regalar (para `PRODUCTO_GRATIS`).
 */
class NivelesViewModel(
    private val repositorio: RecompensasRepository,
    private val cargarProductos: suspend () -> ResultadoCatalogo<List<OpcionProducto>>,
) : ViewModel() {

    private val _estado = MutableStateFlow(NivelesUiState())
    val estado: StateFlow<NivelesUiState> = _estado.asStateFlow()

    init {
        cargar()
    }

    // ---------------------------------------------------------------- lista

    fun cargar() {
        if (_estado.value.cargando) return
        _estado.update { it.copy(cargando = true, errorLista = null) }
        viewModelScope.launch {
            when (val r = repositorio.listarTodos()) {
                is ResultadoCatalogo.Exito -> _estado.update {
                    it.copy(cargando = false, niveles = ordenar(r.valor))
                }

                else -> _estado.update { it.copy(cargando = false, errorLista = r.aError()) }
            }
        }
    }

    fun descartarError() = _estado.update { it.copy(errorAccion = null) }

    fun desactivar(nivel: Nivel) = cambiarEstado(nivel.id) { repositorio.desactivar(nivel.id) }

    /** Reactivar puede chocar con otro nivel activo del mismo umbral (409): se muestra el mensaje. */
    fun activar(nivel: Nivel) = cambiarEstado(nivel.id) { repositorio.activar(nivel.id) }

    private fun cambiarEstado(id: Long, llamada: suspend () -> ResultadoCatalogo<Nivel>) {
        if (_estado.value.procesandoId != null) return
        _estado.update { it.copy(procesandoId = id, errorAccion = null) }
        viewModelScope.launch {
            when (val r = llamada()) {
                is ResultadoCatalogo.Exito -> _estado.update {
                    it.copy(procesandoId = null, niveles = reemplazar(it.niveles, r.valor))
                }

                else -> {
                    _estado.update { it.copy(procesandoId = null, errorAccion = r.aError()) }
                    if (r == ResultadoCatalogo.NoEncontrado) cargar()
                }
            }
        }
    }

    // ---------------------------------------------------------------- formulario

    fun nuevoNivel() {
        _estado.update { it.copy(formulario = FormularioNivelUiState(), errorAccion = null) }
    }

    fun editar(nivel: Nivel) {
        _estado.update {
            it.copy(
                errorAccion = null,
                formulario = FormularioNivelUiState(
                    editando = nivel,
                    nombre = nivel.nombre,
                    descripcion = nivel.descripcion.orEmpty(),
                    tipo = nivel.tipo,
                    valor = if (nivel.tipo == TipoRecompensa.PRODUCTO_GRATIS) "" else nivel.valor.stripTrailingZeros().toPlainString(),
                    productoId = nivel.productoGratisId,
                    puntosMinimos = nivel.puntosMinimos.toString(),
                    costoPuntos = nivel.costoPuntos.toString(),
                    usoUnico = nivel.usoUnico,
                    vigenteDesde = nivel.vigenteDesde.orEmpty(),
                    vigenteHasta = nivel.vigenteHasta.orEmpty(),
                ),
            )
        }
        if (nivel.tipo == TipoRecompensa.PRODUCTO_GRATIS) pedirProductos()
    }

    fun cerrarFormulario() = _estado.update { if (it.formulario?.guardando == true) it else it.copy(formulario = null) }

    fun onNombreChange(v: String) = cambiar(CampoNivel.NOMBRE) { it.copy(nombre = v) }
    fun onDescripcionChange(v: String) = cambiar(CampoNivel.DESCRIPCION) { it.copy(descripcion = v) }
    fun onValorChange(v: String) = cambiar(CampoNivel.VALOR) { it.copy(valor = v) }
    fun onProductoChange(id: Long) = cambiar(CampoNivel.PRODUCTO) { it.copy(productoId = id) }
    fun onPuntosMinimosChange(v: String) = cambiar(CampoNivel.PUNTOS_MINIMOS, CampoNivel.COSTO_PUNTOS) { it.copy(puntosMinimos = v) }
    fun onCostoPuntosChange(v: String) = cambiar(CampoNivel.COSTO_PUNTOS) { it.copy(costoPuntos = v) }
    fun onUsoUnicoChange(v: Boolean) = cambiar() { it.copy(usoUnico = v) }
    fun onVigenteDesdeChange(v: String) = cambiar(CampoNivel.VIGENTE_DESDE, CampoNivel.VIGENTE_HASTA) { it.copy(vigenteDesde = v) }
    fun onVigenteHastaChange(v: String) = cambiar(CampoNivel.VIGENTE_HASTA) { it.copy(vigenteHasta = v) }

    fun onTipoChange(tipo: TipoRecompensa) {
        cambiar(CampoNivel.VALOR, CampoNivel.PRODUCTO) { it.copy(tipo = tipo) }
        if (tipo == TipoRecompensa.PRODUCTO_GRATIS) pedirProductos()
    }

    fun reintentarProductos() = pedirProductos(forzar = true)

    private fun pedirProductos(forzar: Boolean = false) {
        val actual = _estado.value
        if (actual.cargandoProductos || (actual.productos.isNotEmpty() && !forzar)) return
        _estado.update { it.copy(cargandoProductos = true, errorProductos = false) }
        viewModelScope.launch {
            val r = cargarProductos()
            _estado.update {
                if (r is ResultadoCatalogo.Exito) {
                    it.copy(cargandoProductos = false, productos = r.valor.sortedBy { p -> p.nombre.lowercase() })
                } else {
                    it.copy(cargandoProductos = false, errorProductos = true)
                }
            }
        }
    }

    /** "Guardar nivel" (RF-54). */
    fun guardar() {
        val estado = _estado.value
        val f = estado.formulario ?: return
        if (f.guardando) return
        val errores = validar(f, estado.niveles)
        if (errores.isNotEmpty()) {
            actualizarFormulario { it.copy(errores = errores, error = null) }
            return
        }
        val datos = f.aDatos()
        actualizarFormulario { it.copy(guardando = true, errores = emptyMap(), error = null) }
        viewModelScope.launch {
            val editando = f.editando
            val r = if (editando == null) repositorio.crear(datos) else repositorio.editar(editando.id, datos)
            when (r) {
                is ResultadoCatalogo.Exito -> _estado.update {
                    it.copy(formulario = null, niveles = reemplazar(it.niveles, r.valor))
                }

                else -> {
                    val campos = when (r) {
                        is ResultadoCatalogo.DatosInvalidos -> r.campos
                        is ResultadoCatalogo.Conflicto -> r.campos
                        else -> emptyMap()
                    }
                    val delServidor = campos.mapNotNull { (clave, mensaje) ->
                        CAMPOS_SERVIDOR[clave]?.let { it to ErrorCampoNivel.Servidor(mensaje) }
                    }.toMap()
                    // Si el servidor señaló un campo, el aviso general sobra.
                    val general = if (delServidor.isNotEmpty()) null else r.aError()
                    actualizarFormulario { it.copy(guardando = false, errores = delServidor, error = general) }
                    if (r == ResultadoCatalogo.NoEncontrado) cargar()
                }
            }
        }
    }

    private fun cambiar(vararg limpiar: CampoNivel, cambio: (FormularioNivelUiState) -> FormularioNivelUiState) =
        actualizarFormulario { f ->
            if (f.guardando) f else cambio(f).copy(errores = f.errores - limpiar.toSet(), error = null)
        }

    private fun actualizarFormulario(cambio: (FormularioNivelUiState) -> FormularioNivelUiState) =
        _estado.update { it.copy(formulario = it.formulario?.let(cambio)) }

    /** 401 no muestra nada: el cliente HTTP ya cerró la sesión. */
    private fun ResultadoCatalogo<*>.aError(): ErrorNiveles? = when (this) {
        is ResultadoCatalogo.Exito -> null
        is ResultadoCatalogo.DatosInvalidos -> ErrorNiveles.DelServidor(mensaje)
        is ResultadoCatalogo.Conflicto -> ErrorNiveles.DelServidor(mensaje)
        ResultadoCatalogo.SesionInvalida -> null
        is ResultadoCatalogo.SinPermiso -> ErrorNiveles.SinPermiso(mensaje)
        ResultadoCatalogo.NoEncontrado -> ErrorNiveles.NoEncontrado
        ResultadoCatalogo.SinConexion -> ErrorNiveles.SinConexion
        ResultadoCatalogo.ErrorDelServidor -> ErrorNiveles.ErrorDelServidor
    }

    companion object {
        /** Igual que el backend (docs/api-recompensas.md). */
        const val MAX_NOMBRE = 100
        const val MAX_DESCRIPCION = 255
        const val MAX_PUNTOS = 100_000

        private val CIEN = BigDecimal("100")

        /** Campo del backend → campo del formulario. */
        private val CAMPOS_SERVIDOR = mapOf(
            "nombre" to CampoNivel.NOMBRE,
            "descripcion" to CampoNivel.DESCRIPCION,
            "valor" to CampoNivel.VALOR,
            "productoGratisId" to CampoNivel.PRODUCTO,
            "puntosMinimos" to CampoNivel.PUNTOS_MINIMOS,
            "costoPuntos" to CampoNivel.COSTO_PUNTOS,
            "vigenteDesde" to CampoNivel.VIGENTE_DESDE,
            "vigenteHasta" to CampoNivel.VIGENTE_HASTA,
        )

        /** Las reglas del backend, para avisar antes de enviar. */
        internal fun validar(f: FormularioNivelUiState, niveles: List<Nivel>): Map<CampoNivel, ErrorCampoNivel> {
            val errores = linkedMapOf<CampoNivel, ErrorCampoNivel>()
            val nombre = f.nombre.trim()
            when {
                nombre.isEmpty() -> errores[CampoNivel.NOMBRE] = ErrorCampoNivel.Obligatorio
                nombre.length > MAX_NOMBRE -> errores[CampoNivel.NOMBRE] = ErrorCampoNivel.DemasiadoLargo(MAX_NOMBRE)
            }
            if (f.descripcion.trim().length > MAX_DESCRIPCION) {
                errores[CampoNivel.DESCRIPCION] = ErrorCampoNivel.DemasiadoLargo(MAX_DESCRIPCION)
            }
            when (f.tipo) {
                TipoRecompensa.PRODUCTO_GRATIS ->
                    if (f.productoId == null) errores[CampoNivel.PRODUCTO] = ErrorCampoNivel.Obligatorio

                else -> {
                    val valor = leerDecimal(f.valor)
                    when {
                        f.valor.isBlank() -> errores[CampoNivel.VALOR] = ErrorCampoNivel.Obligatorio
                        valor == null -> errores[CampoNivel.VALOR] = ErrorCampoNivel.NumeroInvalido
                        f.tipo == TipoRecompensa.DESCUENTO_PORCENTAJE && (valor.signum() <= 0 || valor > CIEN) ->
                            errores[CampoNivel.VALOR] = ErrorCampoNivel.PorcentajeFueraDeRango
                        valor.signum() <= 0 -> errores[CampoNivel.VALOR] = ErrorCampoNivel.DebeSerMayorQueCero
                    }
                }
            }
            val umbral = f.puntosMinimos.trim().toIntOrNull()
            when {
                f.puntosMinimos.isBlank() -> errores[CampoNivel.PUNTOS_MINIMOS] = ErrorCampoNivel.Obligatorio
                umbral == null || umbral < 1 || umbral > MAX_PUNTOS ->
                    errores[CampoNivel.PUNTOS_MINIMOS] = ErrorCampoNivel.FueraDeRango(1, MAX_PUNTOS)
                // Mismo umbral que otro nivel activo (el nivel que se edita no cuenta).
                activaAlGuardar(f) && niveles.any { it.activa && it.id != f.editando?.id && it.puntosMinimos == umbral } ->
                    errores[CampoNivel.PUNTOS_MINIMOS] = ErrorCampoNivel.UmbralRepetido
            }
            val costo = f.costoPuntos.trim().toIntOrNull()
            when {
                f.costoPuntos.isBlank() -> errores[CampoNivel.COSTO_PUNTOS] = ErrorCampoNivel.Obligatorio
                costo == null || costo < 0 || costo > MAX_PUNTOS ->
                    errores[CampoNivel.COSTO_PUNTOS] = ErrorCampoNivel.FueraDeRango(0, MAX_PUNTOS)
                umbral != null && costo > umbral -> errores[CampoNivel.COSTO_PUNTOS] = ErrorCampoNivel.CostoMayorQueUmbral
            }
            val desde = leerFecha(f.vigenteDesde)
            val hasta = leerFecha(f.vigenteHasta)
            if (f.vigenteDesde.isNotBlank() && desde == null) errores[CampoNivel.VIGENTE_DESDE] = ErrorCampoNivel.FechaInvalida
            if (f.vigenteHasta.isNotBlank() && hasta == null) {
                errores[CampoNivel.VIGENTE_HASTA] = ErrorCampoNivel.FechaInvalida
            } else if (desde != null && hasta != null && hasta.isBefore(desde)) {
                errores[CampoNivel.VIGENTE_HASTA] = ErrorCampoNivel.FechasAlReves
            }
            return errores
        }

        /** Un nivel nuevo nace activo; al editar se conserva su estado. */
        private fun activaAlGuardar(f: FormularioNivelUiState) = f.editando?.activa ?: true

        /** Acepta coma o punto decimal ("12,5"). */
        internal fun leerDecimal(texto: String): BigDecimal? =
            texto.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toBigDecimalOrNull()

        private fun leerFecha(texto: String): LocalDate? =
            texto.trim().takeIf { it.isNotEmpty() }?.let {
                try {
                    LocalDate.parse(it)
                } catch (e: DateTimeParseException) {
                    null
                }
            }

        private fun FormularioNivelUiState.aDatos() = DatosNivel(
            nombre = nombre.trim(),
            descripcion = descripcion.trim().takeIf { it.isNotEmpty() },
            tipo = tipo,
            valor = if (tipo == TipoRecompensa.PRODUCTO_GRATIS) BigDecimal.ZERO else leerDecimal(valor)!!,
            productoGratisId = productoId.takeIf { tipo == TipoRecompensa.PRODUCTO_GRATIS },
            puntosMinimos = puntosMinimos.trim().toInt(),
            costoPuntos = costoPuntos.trim().toInt(),
            usoUnico = usoUnico,
            activa = activaAlGuardar(this),
            vigenteDesde = vigenteDesde.trim().takeIf { it.isNotEmpty() },
            vigenteHasta = vigenteHasta.trim().takeIf { it.isNotEmpty() },
        )

        private fun ordenar(lista: List<Nivel>) = lista.sortedWith(compareBy<Nivel>({ it.puntosMinimos }, { it.id }))

        private fun reemplazar(lista: List<Nivel>, nuevo: Nivel) = ordenar(lista.filterNot { it.id == nuevo.id } + nuevo)

        fun factory(
            repositorio: RecompensasRepository,
            cargarProductos: suspend () -> ResultadoCatalogo<List<OpcionProducto>>,
        ): ViewModelProvider.Factory = viewModelFactory { initializer { NivelesViewModel(repositorio, cargarProductos) } }
    }
}
