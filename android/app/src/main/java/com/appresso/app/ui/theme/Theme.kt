package com.appresso.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

// Sin color dinámico de Android 12+, para que los colores coincidan con la guía de Figma.
private val EsquemaClaro = with(ColoresClaros) {
    lightColorScheme(
        primary = primario,
        onPrimary = sobrePrimario,
        secondary = acento,
        onSecondary = sobreColor,
        tertiary = listo,
        onTertiary = sobreColor,
        background = fondo,
        onBackground = texto,
        surface = superficie,
        onSurface = texto,
        onSurfaceVariant = textoSecundario,
        outline = primario.copy(alpha = 0.2f),
        error = error,
        onError = sobreColor,
    )
}

// Aquí sí se definen los contenedores: los diálogos y menús de Material saldrían morados.
private val EsquemaOscuro = with(ColoresOscuros) {
    darkColorScheme(
        primary = primario,
        onPrimary = sobrePrimario,
        primaryContainer = superficieSuave,
        onPrimaryContainer = texto,
        secondary = acento,
        onSecondary = sobreColor,
        secondaryContainer = superficieSuave,
        onSecondaryContainer = texto,
        tertiary = listo,
        onTertiary = sobreColor,
        background = fondo,
        onBackground = texto,
        surface = superficie,
        onSurface = texto,
        surfaceVariant = superficieSuave,
        onSurfaceVariant = textoSecundario,
        surfaceTint = primario,
        surfaceContainerLowest = fondo,
        surfaceContainerLow = superficie,
        surfaceContainer = superficie,
        surfaceContainerHigh = superficie,
        surfaceContainerHighest = superficieSuave,
        inverseSurface = texto,
        inverseOnSurface = fondo,
        inversePrimary = cabecera,
        outline = primario.copy(alpha = 0.35f),
        outlineVariant = linea,
        error = error,
        onError = sobreColor,
    )
}

private val LocalColores = staticCompositionLocalOf { ColoresClaros }

object AppressoTheme {
    /** Colores de la app en el modo actual, p. ej. `AppressoTheme.colores.texto`. */
    val colores: ColoresAppresso
        @Composable
        @ReadOnlyComposable
        get() = LocalColores.current
}

@Composable
fun AppressoTheme(oscuro: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColores provides if (oscuro) ColoresOscuros else ColoresClaros) {
        MaterialTheme(
            colorScheme = if (oscuro) EsquemaOscuro else EsquemaClaro,
            typography = Typography,
            content = content,
        )
    }
}
