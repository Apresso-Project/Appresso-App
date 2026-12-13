package com.appresso.app.data.recompensas

import com.appresso.app.data.catalogo.ResultadoCatalogo

/**
 * Niveles de recompensa del administrador (SCRUM-159). Los errores llegan como [ResultadoCatalogo]:
 * `Conflicto` con `campos.puntosMinimos` es el umbral repetido; `DatosInvalidos` trae el campo.
 */
interface RecompensasRepository {

    /** Todos los niveles, también desactivados y vencidos, del umbral más bajo al más alto. */
    suspend fun listarTodos(): ResultadoCatalogo<List<Nivel>>

    suspend fun crear(datos: DatosNivel): ResultadoCatalogo<Nivel>

    suspend fun editar(id: Long, datos: DatosNivel): ResultadoCatalogo<Nivel>

    suspend fun desactivar(id: Long): ResultadoCatalogo<Nivel>

    /** 409 si otro nivel activo ya tiene ese umbral. */
    suspend fun activar(id: Long): ResultadoCatalogo<Nivel>
}
