package com.appresso.app.ui.inicio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.appresso.app.R
import com.appresso.app.data.auth.Rol
import com.appresso.app.data.catalogo.Producto
import com.appresso.app.data.tema.ModoTema
import com.appresso.app.permisos.Opcion
import com.appresso.app.permisos.opcionesPara
import com.appresso.app.ui.catalogo.ResumenStockBajo
import com.appresso.app.ui.componentes.EncabezadoOnda
import com.appresso.app.ui.componentes.SelectorTema
import com.appresso.app.ui.componentes.TituloEnCabecera
import com.appresso.app.ui.theme.AppressoTheme

/**
 * Inicio de cada rol (SCRUM-48): solo muestra las opciones que [opcionesPara] le da a ese rol.
 * Solo dibuja; quién decide las opciones es `Permisos.kt` y la navegación, `AppressoRaiz`.
 */
@Composable
fun InicioScreen(
    nombre: String,
    rol: Rol,
    opciones: List<Opcion>,
    onAbrir: (Opcion) -> Unit,
    modoTema: ModoTema,
    onCambiarTema: (ModoTema) -> Unit,
    onCerrarSesion: () -> Unit,
    modifier: Modifier = Modifier,
    productosConStockBajo: List<Producto> = emptyList(),
    estadoLista: LazyListState = rememberLazyListState(),
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppressoTheme.colores.fondo),
    ) {
        EncabezadoOnda {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.appresso_emblema),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
                )
                Column(modifier = Modifier.weight(1f)) {
                    TituloEnCabecera(
                        titulo = stringResource(R.string.inicio_saludo, nombre),
                        etiqueta = stringResource(rol.nombreVisible()),
                    )
                }
            }
        }

        LazyColumn(
            state = estadoLista,
            modifier = Modifier
                .weight(1f)
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (productosConStockBajo.isNotEmpty()) {
                item(key = "stock-bajo") {
                    ResumenStockBajo(productosConStockBajo) { onAbrir(Opcion.PRODUCTOS_E_INVENTARIO) }
                }
            }
            items(opciones, key = { it.name }) { opcion ->
                TarjetaOpcion(opcion = opcion, onClick = { onAbrir(opcion) })
            }
            item(key = "tema") { SelectorTema(modoTema, onCambiarTema) }
            item(key = "cerrar-sesion") {
                OutlinedButton(
                    onClick = onCerrarSesion,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AppressoTheme.colores.primario),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = AppressoTheme.colores.primario),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .heightIn(min = 54.dp),
                ) {
                    Text(
                        text = stringResource(R.string.inicio_cerrar_sesion),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TarjetaOpcion(opcion: Opcion, onClick: () -> Unit) {
    val titulo = stringResource(opcion.titulo())
    val forma = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(forma)
            .background(AppressoTheme.colores.superficie)
            .border(1.dp, AppressoTheme.colores.linea, forma)
            .clickable(role = Role.Button, onClickLabel = titulo, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = titulo, style = MaterialTheme.typography.titleMedium, color = AppressoTheme.colores.primario)
            Text(
                text = stringResource(opcion.descripcion()),
                style = MaterialTheme.typography.bodyMedium,
                color = AppressoTheme.colores.textoSecundario,
            )
        }
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = AppressoTheme.colores.primario,
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun InicioAdministradorPreview() {
    AppressoTheme {
        InicioScreen(
            nombre = "Administrador de prueba",
            rol = Rol.ADMINISTRADOR,
            opciones = opcionesPara(Rol.ADMINISTRADOR),
            onAbrir = {},
            modoTema = ModoTema.SISTEMA,
            onCambiarTema = {},
            onCerrarSesion = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 800)
@Composable
private fun InicioMeseroPreview() {
    AppressoTheme {
        InicioScreen(
            nombre = "Ana",
            rol = Rol.MESERO,
            opciones = opcionesPara(Rol.MESERO),
            onAbrir = {},
            modoTema = ModoTema.SISTEMA,
            onCambiarTema = {},
            onCerrarSesion = {},
        )
    }
}
