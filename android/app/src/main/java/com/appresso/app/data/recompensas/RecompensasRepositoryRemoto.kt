package com.appresso.app.data.recompensas

import com.appresso.app.data.catalogo.ResultadoCatalogo
import com.appresso.app.data.catalogo.ejecutarConsulta
import com.appresso.app.data.remote.RecompensaBody
import com.appresso.app.data.remote.RecompensaDto
import com.appresso.app.data.remote.RecompensasApi

class RecompensasRepositoryRemoto(private val api: RecompensasApi) : RecompensasRepository {

    override suspend fun listarTodos(): ResultadoCatalogo<List<Nivel>> =
        ejecutarConsulta({ api.listar(todas = true) }) { lista -> lista.mapNotNull { it.aNivel() } }

    override suspend fun crear(datos: DatosNivel): ResultadoCatalogo<Nivel> =
        ejecutarConsulta({ api.crear(datos.aBody()) }) { it.aNivelOError() }

    override suspend fun editar(id: Long, datos: DatosNivel): ResultadoCatalogo<Nivel> =
        ejecutarConsulta({ api.editar(id, datos.aBody()) }) { it.aNivelOError() }

    override suspend fun desactivar(id: Long): ResultadoCatalogo<Nivel> =
        ejecutarConsulta({ api.desactivar(id) }) { it.aNivelOError() }

    override suspend fun activar(id: Long): ResultadoCatalogo<Nivel> =
        ejecutarConsulta({ api.activar(id) }) { it.aNivelOError() }
}

/** Un tipo que la app no conoce se omite de la lista en vez de romperla. */
internal fun RecompensaDto.aNivel(): Nivel? {
    val tipo = TipoRecompensa.entries.firstOrNull { it.name == tipo } ?: return null
    return Nivel(
        id = id,
        nombre = nombre,
        descripcion = descripcion?.takeIf { it.isNotBlank() },
        tipo = tipo,
        valor = valor,
        productoGratisId = productoGratisId,
        productoGratisNombre = productoGratisNombre,
        puntosMinimos = puntosMinimos,
        costoPuntos = costoPuntos,
        usoUnico = usoUnico,
        activa = activa,
        vigenteDesde = vigenteDesde,
        vigenteHasta = vigenteHasta,
    )
}

private fun RecompensaDto.aNivelOError(): Nivel =
    aNivel() ?: throw kotlinx.serialization.SerializationException("Tipo de recompensa desconocido: $tipo")

private fun DatosNivel.aBody() = RecompensaBody(
    nombre = nombre.trim(),
    descripcion = descripcion?.trim()?.takeIf { it.isNotEmpty() },
    tipo = tipo.name,
    valor = valor,
    productoGratisId = productoGratisId.takeIf { tipo == TipoRecompensa.PRODUCTO_GRATIS },
    puntosMinimos = puntosMinimos,
    costoPuntos = costoPuntos,
    usoUnico = usoUnico,
    activa = activa,
    vigenteDesde = vigenteDesde?.takeIf { it.isNotBlank() },
    vigenteHasta = vigenteHasta?.takeIf { it.isNotBlank() },
)
