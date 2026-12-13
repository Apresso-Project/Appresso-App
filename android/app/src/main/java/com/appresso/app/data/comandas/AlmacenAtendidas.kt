package com.appresso.app.data.comandas

import android.content.SharedPreferences

/**
 * Las comandas cuyo aviso «lista» el mesero ya atendió en este dispositivo (5.2.1, SCRUM-150).
 *
 * El aviso en sí no se guarda: sale siempre de las comandas que el servidor tiene en `LISTA`. Lo único
 * que se recuerda aquí es cuáles ya se atendieron, para que el aviso no vuelva al reabrir la app. Es
 * por dispositivo: atender en un teléfono no oculta el aviso en otro.
 */
interface AlmacenAtendidas {
    fun leer(): Set<Long>
    fun guardar(ids: Set<Long>)
}

/** Para pruebas y como respaldo: se pierde al cerrar la app. */
class AlmacenAtendidasEnMemoria(inicial: Set<Long> = emptySet()) : AlmacenAtendidas {
    private var ids: Set<Long> = inicial
    override fun leer(): Set<Long> = ids
    override fun guardar(ids: Set<Long>) {
        this.ids = ids.toSet()
    }
}

/** Sobrevive a cerrar la app. Solo guarda números de comanda, nada personal. */
class AlmacenAtendidasPreferencias(
    private val preferencias: SharedPreferences,
    private val clave: String = "comandas_listas_atendidas",
) : AlmacenAtendidas {
    override fun leer(): Set<Long> =
        preferencias.getStringSet(clave, emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }.toSet()

    override fun guardar(ids: Set<Long>) {
        preferencias.edit().putStringSet(clave, ids.map { it.toString() }.toSet()).apply()
    }
}
