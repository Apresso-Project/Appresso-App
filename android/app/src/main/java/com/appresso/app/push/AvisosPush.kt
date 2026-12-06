package com.appresso.app.push

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Cómo llegan los avisos push a las pantallas abiertas (6.3.2):
 * - [solicitudesRetiro] emite cuando llega un aviso con la app abierta: la lista de solicitudes se
 *   vuelve a pedir sola.
 * - [seccionPedida] es la sección que se pidió abrir tocando una notificación; la raíz la abre y la
 *   consume con [atendida].
 */
class AvisosPush {

    private val _solicitudesRetiro = MutableSharedFlow<AvisoSolicitudRetiro>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val solicitudesRetiro: SharedFlow<AvisoSolicitudRetiro> = _solicitudesRetiro.asSharedFlow()

    private val _seccionPedida = MutableStateFlow<String?>(null)
    val seccionPedida: StateFlow<String?> = _seccionPedida.asStateFlow()

    fun llego(aviso: AvisoSolicitudRetiro) {
        _solicitudesRetiro.tryEmit(aviso)
    }

    /** [tipo]: el `datos.tipo` de la notificación tocada (p. ej. [AvisoSolicitudRetiro.TIPO]). */
    fun abrir(tipo: String?) {
        if (tipo != null) _seccionPedida.value = tipo
    }

    fun atendida() {
        _seccionPedida.value = null
    }
}
