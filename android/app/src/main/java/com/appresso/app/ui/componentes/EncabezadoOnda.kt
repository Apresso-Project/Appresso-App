package com.appresso.app.ui.componentes

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.ui.theme.Caramel
import com.appresso.app.ui.theme.Cream
import com.appresso.app.ui.theme.Espresso
import com.appresso.app.ui.theme.Ink
import com.appresso.app.ui.theme.Muted
import com.appresso.app.ui.theme.White

/*
 * Piezas visuales de la propuesta de diseño del cliente (encabezado con onda, buscador y pestañas).
 * Solo dibujan: no conocen repositorios ni ViewModels. No usan la librería de íconos de Material
 * (el proyecto no la incluye); los íconos se dibujan con Canvas.
 */

/** Tonos suaves derivados de la paleta, solo para fondos y bordes. */
internal val EspressoSuave = Color(0xFF6A4434)
internal val CaramelSuave = Color(0xFFF3E2D0)
internal val Linea = Color(0xFFEADFD0)
/** Texto sobre fondos de advertencia: el amarillo de la paleta no alcanza el contraste mínimo. */
internal val TextoAdvertencia = Color(0xFF8A5E0F)

/** Borde inferior en forma de onda del encabezado. */
class OndaInferiorShape(private val alturaOnda: Dp = 28.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val h = with(density) { alturaOnda.toPx() }
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height - h)
            cubicTo(
                size.width * 0.70f, size.height - h * 1.8f,
                size.width * 0.35f, size.height + h * 0.4f,
                0f, size.height - h * 0.4f,
            )
            close()
        }
        return Outline.Generic(path)
    }
}

/**
 * Encabezado espresso con onda inferior y un círculo decorativo. Se pinta detrás de la barra de
 * estado (así sus íconos claros se siguen viendo) y deja el espacio de esa barra.
 */
@Composable
fun EncabezadoOnda(
    modifier: Modifier = Modifier,
    contenido: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(OndaInferiorShape())
            .background(Espresso)
            .drawBehind {
                drawCircle(
                    color = EspressoSuave.copy(alpha = 0.55f),
                    radius = size.width * 0.32f,
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                )
            }
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 44.dp),
        content = contenido,
    )
}

@Composable
internal fun TituloEnCabecera(titulo: String, etiqueta: String = stringResource(R.string.app_name)) {
    Text(
        text = etiqueta,
        style = MaterialTheme.typography.labelLarge,
        color = Cream.copy(alpha = 0.85f),
    )
    Text(
        text = titulo,
        style = MaterialTheme.typography.headlineMedium,
        color = Cream,
        modifier = Modifier.semantics { heading() },
    )
}

/** Botón circular «atrás» para poner sobre el encabezado (48 dp de área táctil). */
@Composable
fun BotonAtras(descripcion: String, onClick: () -> Unit, modifier: Modifier = Modifier, habilitado: Boolean = true) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(White.copy(alpha = if (habilitado) 0.92f else 0.5f))
            .clickable(enabled = habilitado, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = descripcion },
    ) {
        Canvas(Modifier.size(20.dp)) {
            val trazo = 2.2.dp.toPx()
            val y = size.height / 2
            drawLine(Espresso, Offset(size.width * 0.15f, y), Offset(size.width * 0.9f, y), trazo, StrokeCap.Round)
            drawLine(Espresso, Offset(size.width * 0.15f, y), Offset(size.width * 0.5f, size.height * 0.15f), trazo, StrokeCap.Round)
            drawLine(Espresso, Offset(size.width * 0.15f, y), Offset(size.width * 0.5f, size.height * 0.85f), trazo, StrokeCap.Round)
        }
    }
}

/** Lupa dibujada (decorativa: el campo ya tiene su propio texto de ayuda). */
@Composable
private fun Lupa(color: Color) {
    Canvas(Modifier.size(20.dp)) {
        val trazo = 2.dp.toPx()
        val radio = size.minDimension * 0.32f
        val centro = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(color, radio, centro, style = Stroke(trazo))
        val inicio = centro + Offset(radio * 0.72f, radio * 0.72f)
        drawLine(color, inicio, Offset(size.width * 0.9f, size.height * 0.9f), trazo, StrokeCap.Round)
    }
}

/** Campo de búsqueda blanco de una línea, con botón para borrar lo escrito. */
@Composable
fun BarraBusqueda(
    valor: String,
    onCambio: (String) -> Unit,
    placeholder: String,
    descripcionBorrar: String,
    modifier: Modifier = Modifier,
) {
    val foco = LocalFocusManager.current
    BasicTextField(
        value = valor,
        onValueChange = onCambio,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
        cursorBrush = SolidColor(Caramel),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { foco.clearFocus() }),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = placeholder },
        decorationBox = { campo ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(White)
                    .padding(start = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Lupa(Muted)
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (valor.isEmpty()) {
                        Text(
                            placeholder,
                            color = Muted,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    campo()
                }
                if (valor.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(role = Role.Button) { onCambio("") }
                            .semantics { contentDescription = descripcionBorrar },
                    ) {
                        Text("✕", color = Muted, style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    Spacer(Modifier.width(14.dp))
                }
            }
        },
    )
}

/** Pestaña de texto con subrayado caramelo cuando está activa. */
@Composable
fun PestanaTexto(texto: String, activa: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .widthIn(min = 48.dp)
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Tab
                selected = activa
            }
            .padding(horizontal = 6.dp, vertical = 10.dp),
    ) {
        Text(
            texto,
            style = if (activa) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            // El texto activo va en espresso (el caramelo sobre crema no llega al contraste mínimo).
            color = if (activa) Espresso else Muted,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .width(24.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (activa) Caramel else Color.Transparent),
        )
    }
}
