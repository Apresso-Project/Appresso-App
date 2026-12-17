package com.appresso.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Paleta Appresso (guía de estilo en Figma: Appresso/Colors). Es privada a propósito: las pantallas
// piden el color por su función (`AppressoTheme.colores.texto`), para que sirva en claro y en oscuro.
private val Espresso = Color(0xFF4A2C20)
private val Caramel = Color(0xFFC47A3C)
private val Cream = Color(0xFFF8F3EA)
private val Ink = Color(0xFF29211D)
private val Muted = Color(0xFF756B65)
private val White = Color(0xFFFFFFFF)
private val Leaf = Color(0xFF6B8E5A)
private val Success = Color(0xFF3E8E5B)
private val Warning = Color(0xFFE5A93D)
private val Error = Color(0xFFC9544D)

/** Los colores de la app según su función, no según su tono. */
@Immutable
data class ColoresAppresso(
    /** Fondo de las pantallas y de las franjas dentro de una tarjeta. */
    val fondo: Color,
    /** Tarjetas y campos. */
    val superficie: Color,
    /** Tarjetas destacadas y selección suave. */
    val superficieSuave: Color,
    /** Bordes y separadores discretos. */
    val linea: Color,
    val sombra: Color,
    val texto: Color,
    val textoSecundario: Color,
    /** Texto sobre [superficieSuave]: el amarillo de [advertencia] no alcanza el contraste mínimo. */
    val textoAdvertencia: Color,
    /** Botón principal, y títulos, importes y bordes con el color de la marca. */
    val primario: Color,
    val sobrePrimario: Color,
    /** Subrayados, indicadores de carga y avisos destacados. */
    val acento: Color,
    /** Encabezado con onda; es oscuro en los dos modos, igual que la barra de estado que tapa. */
    val cabecera: Color,
    val adornoCabecera: Color,
    val sobreCabecera: Color,
    val botonCabecera: Color,
    val listo: Color,
    val exito: Color,
    val advertencia: Color,
    val sobreAdvertencia: Color,
    val error: Color,
    /** Texto sobre un relleno de [acento], [primario], [listo], [exito] o [error]. */
    val sobreColor: Color,
    val cocinaPendiente: Color,
    val cocinaEnPreparacion: Color,
    val cocinaLista: Color,
)

internal val ColoresClaros = ColoresAppresso(
    fondo = Cream,
    superficie = White,
    superficieSuave = Color(0xFFF3E2D0),
    linea = Color(0xFFEADFD0),
    sombra = Ink,
    texto = Ink,
    textoSecundario = Muted,
    textoAdvertencia = Color(0xFF8A5E0F),
    primario = Espresso,
    sobrePrimario = Cream,
    acento = Caramel,
    cabecera = Espresso,
    adornoCabecera = Color(0xFF6A4434),
    sobreCabecera = Cream,
    botonCabecera = White,
    listo = Leaf,
    exito = Success,
    advertencia = Warning,
    sobreAdvertencia = Ink,
    error = Error,
    sobreColor = White,
    cocinaPendiente = Color(0xFFFBE7B8),
    cocinaEnPreparacion = Color(0xFFF3CFA8),
    cocinaLista = Color(0xFFCFE3C4),
)

// En oscuro los rellenos son claros y llevan texto oscuro encima ([ColoresAppresso.sobreColor]).
internal val ColoresOscuros = ColoresAppresso(
    fondo = Color(0xFF1C1512),
    superficie = Color(0xFF2A201B),
    superficieSuave = Color(0xFF3B2C22),
    linea = Color(0xFF45362D),
    sombra = Color.Black,
    texto = Color(0xFFF3EAE0),
    textoSecundario = Color(0xFFB8AAA0),
    textoAdvertencia = Color(0xFFF0C878),
    primario = Color(0xFFE3B78C),
    sobrePrimario = Color(0xFF2B1A12),
    acento = Color(0xFFD9965A),
    cabecera = Color(0xFF3A2219),
    adornoCabecera = Color(0xFF54372A),
    sobreCabecera = Cream,
    botonCabecera = Color(0xFFE9DCCB),
    listo = Color(0xFF9DBF8B),
    exito = Color(0xFF7CC598),
    advertencia = Color(0xFFEBBB60),
    sobreAdvertencia = Ink,
    error = Color(0xFFF0948C),
    sobreColor = Color(0xFF211712),
    cocinaPendiente = Color(0xFF4F3D14),
    cocinaEnPreparacion = Color(0xFF55361B),
    cocinaLista = Color(0xFF2F4428),
)
