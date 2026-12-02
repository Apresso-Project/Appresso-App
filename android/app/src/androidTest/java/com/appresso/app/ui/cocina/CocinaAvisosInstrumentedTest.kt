package com.appresso.app.ui.cocina

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.appresso.app.R
import com.appresso.app.data.cocina.ComandaCocina
import com.appresso.app.data.cocina.EstadoCocina
import com.appresso.app.data.cocina.NovedadCocina
import com.appresso.app.tiemporeal.EstadoConexion
import com.appresso.app.tiemporeal.InfoConexion
import com.appresso.app.ui.theme.AppressoTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CocinaAvisosInstrumentedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun losAvisosNoOcultanLaComandaEnUnaPantallaBaja() {
        val mesa = "Mesa de cocina"
        val avisos = (1..MAXIMO_AVISOS).map { numero ->
            AvisoCocina(numero.toLong(), NovedadCocina.ComandaNueva(numero.toLong(), "Mesa $numero"))
        }
        val estado = CocinaUiState(
            comandas = listOf(ComandaCocina(10, mesa, EstadoCocina.PENDIENTE, null, emptyList())),
            avisos = avisos,
        )
        compose.setContent {
            AppressoTheme {
                Box(Modifier.size(width = 320.dp, height = 360.dp)) {
                    CocinaScreen(
                        estado = estado,
                        conexion = InfoConexion(EstadoConexion.CONECTADO),
                        onReintentar = {},
                        onVolver = {},
                    )
                }
            }
        }

        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val textoAviso = contexto.getString(R.string.cocina_aviso_nueva, avisos.first().novedad.mesa)
        compose.onNodeWithText(textoAviso).assertIsDisplayed()
        compose.onNodeWithText(mesa).assertIsDisplayed()
    }
}
