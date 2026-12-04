package com.appresso.app.ui.cliente

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BakeryDining
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LunchDining
import androidx.compose.ui.graphics.vector.ImageVector

data class CategoriaMenu(
    val id: String,
    val nombre: String,
    val icono: ImageVector,
)

data class ProductoMenu(
    val id: String,
    val nombre: String,
    val descripcion: String,
    val categoriaId: String,
    val precio: Int,               // pesos colombianos
    val existencias: Int,
    val stockMinimo: Int = 5,
    val popular: Boolean = false,
    @DrawableRes val imagenRes: Int? = null,   // pon aquí R.drawable.tu_foto cuando la tengas
)

data class PromocionCliente(
    val id: String,
    val titulo: String,
    val descripcion: String,
    val beneficio: String,          // "2x1", "-50 %"
    val costoPuntos: Int,
    val vigencia: String,
    val categoriaId: String,
)

data class RecompensaCliente(
    val id: String,
    val nombre: String,
    val costoPuntos: Int,
    val puntosMinimos: Int,
)

fun formatoPesos(valor: Int): String {
    val miles = valor.toString().reversed().chunked(3).joinToString(".").reversed()
    return "$ $miles"
}

/** Datos de ejemplo para los @Preview. Reemplázalos por lo que llegue del backend. */
object DatosDemo {
    const val nombreCliente = "Laura"
    const val puntosCliente = 24

    val categorias = listOf(
        CategoriaMenu("cafe", "Café", Icons.Outlined.LocalCafe),
        CategoriaMenu("frias", "Fríos", Icons.Outlined.LocalDrink),
        CategoriaMenu("panaderia", "Panadería", Icons.Outlined.BakeryDining),
        CategoriaMenu("postres", "Postres", Icons.Outlined.Cake),
        CategoriaMenu("sanduches", "Sándwiches", Icons.Outlined.LunchDining),
    )

    val productos = listOf(
        ProductoMenu("p1", "Capuchino", "Espresso doble con leche texturizada y canela.", "cafe", 7500, 30, popular = true),
        ProductoMenu("p2", "Americano", "Café de origen del Valle, filtrado al momento.", "cafe", 4500, 40),
        ProductoMenu("p3", "Latte de vainilla", "Espresso, leche y jarabe de vainilla de la casa.", "cafe", 8500, 4, popular = true),
        ProductoMenu("p4", "Frappé de café", "Café frío batido con hielo y crema.", "frias", 11000, 12, popular = true),
        ProductoMenu("p5", "Limonada de coco", "Limón, leche de coco y hielo.", "frias", 9000, 0),   // agotado: no se muestra
        ProductoMenu("p6", "Pandebono", "Recién horneado, con queso costeño.", "panaderia", 2500, 25, popular = true),
        ProductoMenu("p7", "Croissant de almendras", "Hojaldre de mantequilla con crema de almendras.", "panaderia", 6500, 3),
        ProductoMenu("p8", "Torta de zanahoria", "Porción con frosting de queso crema.", "postres", 8000, 8),
        ProductoMenu("p9", "Cheesecake de maracuyá", "Base de galleta y salsa de maracuyá.", "postres", 9500, 6, popular = true),
        ProductoMenu("p10", "Sándwich de pollo", "Pan artesanal, pollo desmechado y vegetales.", "sanduches", 14000, 10),
    )

    val promociones = listOf(
        PromocionCliente("pr1", "Capuchino 2x1", "Válido de lunes a jueves.", "2x1", 30, "Hasta 15 dic", "cafe"),
        PromocionCliente("pr2", "Postre a mitad de precio", "Cualquier postre con tu bebida.", "-50 %", 20, "Hasta 12 dic", "postres"),
        PromocionCliente("pr3", "Frappé + pandebono", "Combo de la tarde.", "Combo", 25, "Esta semana", "frias"),
    )

    val recompensas = listOf(
        RecompensaCliente("r1", "Americano gratis", 15, 10),
        RecompensaCliente("r2", "Pandebono de cortesía", 10, 5),
        RecompensaCliente("r3", "Capuchino grande", 35, 20),
        RecompensaCliente("r4", "Postre del día", 40, 25),
    )
}
