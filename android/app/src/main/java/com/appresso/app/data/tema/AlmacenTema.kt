package com.appresso.app.data.tema

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Apariencia elegida en este dispositivo. */
enum class ModoTema {
    /** El mismo modo del teléfono. */
    SISTEMA,
    CLARO,
    OSCURO;

    fun esOscuro(sistemaOscuro: Boolean): Boolean = when (this) {
        SISTEMA -> sistemaOscuro
        CLARO -> false
        OSCURO -> true
    }

    companion object {
        /** Sin preferencia guardada, o con un valor que ya no existe, se sigue al sistema. */
        fun desde(guardado: String?): ModoTema = entries.firstOrNull { it.name == guardado } ?: SISTEMA
    }
}

/** Recuerda el modo claro u oscuro. Es por dispositivo, no por cuenta: se conserva al cerrar sesión. */
class AlmacenTema(private val preferencias: SharedPreferences) {
    private val _modo = MutableStateFlow(ModoTema.desde(preferencias.getString(CLAVE, null)))
    val modo: StateFlow<ModoTema> = _modo.asStateFlow()

    fun cambiar(modo: ModoTema) {
        _modo.value = modo
        preferencias.edit().putString(CLAVE, modo.name).apply()
    }

    private companion object {
        const val CLAVE = "modo"
    }
}
