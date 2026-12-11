package com.appresso.app.data.recompensas

import java.math.BigDecimal

/** Cómo se aplica la recompensa a la comanda (RF-58). */
enum class TipoRecompensa { DESCUENTO_PORCENTAJE, DESCUENTO_VALOR, PRODUCTO_GRATIS }

/**
 * Un nivel de recompensa (RF-54, 7.2.1): qué se gana, desde cuántos puntos ([puntosMinimos], el
 * umbral) y cuántos se descuentan al canjearlo ([costoPuntos]). Contrato en docs/api-recompensas.md.
 */
data class Nivel(
    val id: Long,
    val nombre: String,
    val descripcion: String?,
    val tipo: TipoRecompensa,
    /** Porcentaje (1 a 100) o pesos; 0 en un producto gratis. */
    val valor: BigDecimal,
    val productoGratisId: Long?,
    val productoGratisNombre: String?,
    val puntosMinimos: Int,
    val costoPuntos: Int,
    val usoUnico: Boolean,
    val activa: Boolean,
    /** `AAAA-MM-DD`, o null si no tiene límite. */
    val vigenteDesde: String?,
    val vigenteHasta: String?,
)

/** Lo que el administrador escribe para crear o editar un nivel. */
data class DatosNivel(
    val nombre: String,
    val descripcion: String?,
    val tipo: TipoRecompensa,
    val valor: BigDecimal,
    val productoGratisId: Long?,
    val puntosMinimos: Int,
    val costoPuntos: Int,
    val usoUnico: Boolean,
    val activa: Boolean,
    val vigenteDesde: String?,
    val vigenteHasta: String?,
)
