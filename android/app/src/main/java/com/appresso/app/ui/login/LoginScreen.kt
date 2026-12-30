package com.appresso.app.ui.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.ui.componentes.EncabezadoOnda
import com.appresso.app.ui.theme.AppressoTheme

@Composable
fun LoginScreen(
    identificador: String,
    contrasena: String,
    onIdentificadorChange: (String) -> Unit,
    onContrasenaChange: (String) -> Unit,
    onEnviar: () -> Unit,
    onCambiarAcceso: () -> Unit,
    modifier: Modifier = Modifier,
    onCrearCuenta: () -> Unit = {},
    onOlvideContrasena: () -> Unit = {},
    accesoPersonal: Boolean = false,
    errorMessage: String? = null,
    isLoading: Boolean = false,
) {
    var mostrar by remember(accesoPersonal) { mutableStateOf(false) }
    val puedeEnviar = identificador.isNotBlank() && contrasena.isNotBlank() && !isLoading

    Box(modifier.fillMaxSize().background(AppressoTheme.colores.cabecera).statusBarsPadding()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AppressoTheme.colores.fondo)
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            EncabezadoLogin()
            OutlinedCard(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 20.dp),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.outlinedCardColors(containerColor = AppressoTheme.colores.superficie),
                border = BorderStroke(1.dp, AppressoTheme.colores.linea),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(if (accesoPersonal) R.string.login_staff_title else R.string.login_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = AppressoTheme.colores.primario,
                        modifier = Modifier.semantics { heading() },
                    )
                    CampoTexto(
                        etiqueta = stringResource(
                            if (accesoPersonal) R.string.login_email_label else R.string.login_identifier_label,
                        ),
                        placeholder = null,
                        valor = identificador,
                        onValorChange = onIdentificadorChange,
                        soloLectura = isLoading,
                        teclado = KeyboardOptions(
                            keyboardType = if (accesoPersonal) KeyboardType.Email else KeyboardType.Text,
                            imeAction = ImeAction.Next,
                        ),
                    )
                    CampoTexto(
                        etiqueta = stringResource(R.string.login_password_label),
                        placeholder = null,
                        valor = contrasena,
                        onValorChange = onContrasenaChange,
                        icono = R.drawable.ic_lock,
                        soloLectura = isLoading,
                        transformacion = if (mostrar) VisualTransformation.None else PasswordVisualTransformation(),
                        teclado = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        acciones = KeyboardActions(onDone = { if (puedeEnviar) onEnviar() }),
                        trailing = {
                            TextButton(onClick = { mostrar = !mostrar }, enabled = !isLoading) {
                                Text(
                                    stringResource(if (mostrar) R.string.login_hide_password else R.string.login_show_password),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        },
                    )
                    if (errorMessage != null) {
                        val error = MaterialTheme.colorScheme.error
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = error,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(error.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }

                    Button(
                        onClick = onEnviar,
                        enabled = puedeEnviar,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = if (isLoading) AppressoTheme.colores.primario else AppressoTheme.colores.linea,
                            disabledContentColor = AppressoTheme.colores.primario,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) {
                        if (isLoading) {
                            val descripcion = stringResource(R.string.login_loading)
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp).semantics { contentDescription = descripcion },
                                color = AppressoTheme.colores.sobrePrimario,
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Text(stringResource(R.string.login_submit), style = MaterialTheme.typography.titleMedium)
                        }
                    }

                    if (!accesoPersonal) {
                        TextButton(
                            onClick = onOlvideContrasena,
                            enabled = !isLoading,
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                        ) {
                            Text(stringResource(R.string.login_forgot_password), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!accesoPersonal) {
                    TextButton(onClick = onCrearCuenta, enabled = !isLoading) {
                        Text(stringResource(R.string.login_create_account), style = MaterialTheme.typography.titleMedium)
                    }
                }
                TextButton(onClick = onCambiarAcceso, enabled = !isLoading) {
                    Text(
                        stringResource(if (accesoPersonal) R.string.login_client_access else R.string.login_staff_title),
                        color = if (isLoading) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f) else AppressoTheme.colores.textoSecundario,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun EncabezadoLogin() {
    EncabezadoOnda {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.appresso_emblema),
                contentDescription = null,
                modifier = Modifier.size(80.dp).clip(RoundedCornerShape(20.dp)),
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
                color = AppressoTheme.colores.sobreCabecera,
            )
            Text(
                text = stringResource(R.string.login_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = AppressoTheme.colores.sobreCabecera.copy(alpha = 0.88f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun LoginClientePreview() {
    AppressoTheme {
        LoginScreen(
            identificador = "",
            contrasena = "",
            onIdentificadorChange = {},
            onContrasenaChange = {},
            onEnviar = {},
            onCambiarAcceso = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 760)
@Composable
private fun LoginPersonalPreview() {
    AppressoTheme {
        LoginScreen(
            identificador = "",
            contrasena = "",
            onIdentificadorChange = {},
            onContrasenaChange = {},
            onEnviar = {},
            onCambiarAcceso = {},
            accesoPersonal = true,
        )
    }
}
