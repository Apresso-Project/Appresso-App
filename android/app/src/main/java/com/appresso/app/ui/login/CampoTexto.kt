package com.appresso.app.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Campo de texto con la etiqueta encima, con el estilo del inicio de sesión. Lo usan también el
 * registro del cliente y la recuperación de contraseña.
 *
 * @param error si no es null, el campo se marca en rojo y el texto se muestra debajo.
 */
@Composable
internal fun CampoTexto(
    etiqueta: String,
    placeholder: String?,
    valor: String,
    onValorChange: (String) -> Unit,
    teclado: KeyboardOptions,
    modifier: Modifier = Modifier,
    icono: Int? = null,
    soloLectura: Boolean = false,
    error: String? = null,
    transformacion: VisualTransformation = VisualTransformation.None,
    acciones: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = etiqueta,
            style = MaterialTheme.typography.labelLarge,
            color = AppressoTheme.colores.texto,
            modifier = Modifier.clearAndSetSemantics { },
        )
        OutlinedTextField(
            value = valor,
            onValueChange = onValorChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = etiqueta },
            singleLine = true,
            // Mientras se espera la respuesta no se puede editar, pero el campo se ve igual.
            readOnly = soloLectura,
            isError = error != null,
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = placeholder?.let { { Text(it, style = MaterialTheme.typography.bodyLarge, color = AppressoTheme.colores.textoSecundario) } },
            leadingIcon = icono?.let {
                { Icon(painterResource(it), contentDescription = null, tint = AppressoTheme.colores.textoSecundario) }
            },
            trailingIcon = trailing,
            supportingText = error?.let { { Text(it) } },
            visualTransformation = transformacion,
            keyboardOptions = teclado,
            keyboardActions = acciones,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AppressoTheme.colores.superficie,
                unfocusedContainerColor = AppressoTheme.colores.superficie,
                errorContainerColor = AppressoTheme.colores.superficie,
                focusedTextColor = AppressoTheme.colores.texto,
                unfocusedTextColor = AppressoTheme.colores.texto,
                errorTextColor = AppressoTheme.colores.texto,
                focusedBorderColor = AppressoTheme.colores.acento,
                unfocusedBorderColor = AppressoTheme.colores.primario.copy(alpha = 0.2f),
                cursorColor = AppressoTheme.colores.acento,
            ),
        )
    }
}
