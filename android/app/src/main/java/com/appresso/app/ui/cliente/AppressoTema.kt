package com.appresso.app.ui.cliente

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

/**
 * Paleta de la guía de estilo de Appresso.
 * Si ya tienes ui/theme/Color.kt con estos mismos valores, puedes borrar este objeto
 * y apuntar las referencias a tus colores.
 */
object AppressoColores {
    val Espresso = Color(0xFF4A2C20)   // Fondo principal, botón primario
    val Caramel = Color(0xFFC47A3C)    // Acento, enlaces, destacados
    val Cream = Color(0xFFF8F3EA)      // Fondo de formularios y pantallas
    val Ink = Color(0xFF29211D)        // Texto principal
    val Muted = Color(0xFF756B65)      // Texto secundario, placeholders
    val White = Color(0xFFFFFFFF)      // Campos y tarjetas
    val Leaf = Color(0xFF6B8E5A)       // Acción "marcar como listo" / canjear
    val Success = Color(0xFF3E8E5B)    // Éxito, estado activo
    val Warning = Color(0xFFE5A93D)    // Advertencia, pendiente
    val Error = Color(0xFFC9544D)      // Error

    // Tonos derivados (solo para fondos suaves y bordes)
    val CaramelSoft = Color(0xFFF3E2D0)
    val EspressoSoft = Color(0xFF6A4434)
    val WarningText = Color(0xFF9A6A12)
    val Line = Color(0xFFEADFD0)
}

/**
 * Fuentes de la guía: Fraunces (títulos) y DM Sans (interfaz).
 * Si ya tienes los .ttf en res/font, reemplaza así:
 *   val Titulo = FontFamily(Font(R.font.fraunces_semibold, FontWeight.SemiBold))
 *   val Cuerpo = FontFamily(Font(R.font.dm_sans_regular), Font(R.font.dm_sans_medium, FontWeight.Medium))
 */
object AppressoFuentes {
    val Titulo: FontFamily = FontFamily.Serif
    val Cuerpo: FontFamily = FontFamily.SansSerif
}

/** Radios de borde de la guía (12, 16, 24 dp). */
object AppressoFormas {
    val Boton = RoundedCornerShape(12.dp)
    val Tarjeta = RoundedCornerShape(16.dp)
    val TarjetaGrande = RoundedCornerShape(24.dp)
    val Pildora = RoundedCornerShape(50)
}
