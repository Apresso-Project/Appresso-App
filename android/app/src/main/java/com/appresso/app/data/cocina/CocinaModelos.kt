package com.appresso.app.data.cocina

import java.time.Instant

/** Los tres estados que cocina ve (RF-23); las comandas sin enviar o cerradas no llegan. */
enum class EstadoCocina {
    /** Enviada por el mesero, todavía sin empezar (`ENVIADA`). */
    PENDIENTE,
    EN_PREPARACION,
    LISTA,
}

/** Un producto de una comanda tal como lo lee cocina (RF-24). */
data class ItemCocina(
    val producto: String,
    val cantidad: Int,
    /** Completas, sin recortar; null si no hay. */
    val observaciones: String?,
    /** Producto agregado después de enviar la comanda: cocina lo resalta como «Agregado» (RF-21). */
    val agregado: Boolean,
    /** Producto quitado después de enviar la comanda: ya no se prepara, se marca «Eliminado» (5.1.1). */
    val eliminado: Boolean = false,
    /**
     * Identifica el producto dentro de su grupo (vigentes o eliminados) para saber qué es nuevo entre dos
     * consultas. Null si el servidor no lo envía (versiones anteriores a 5.1.1).
     */
    val id: Long? = null,
)

data class ComandaCocina(
    val id: Long,
    val mesa: String,
    val estado: EstadoCocina,
    /** Cuándo la envió el mesero (hora de llegada a cocina); null si el servidor no lo dio o no se pudo leer. */
    val fechaEnvio: Instant?,
    /** Primero los vigentes en el orden en que se pidieron; al final los eliminados. */
    val items: List<ItemCocina>,
)
