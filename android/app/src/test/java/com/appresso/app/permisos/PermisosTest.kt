package com.appresso.app.permisos

import com.appresso.app.data.auth.Rol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Qué ve cada rol (SCRUM-48), verificado con los cinco roles. Las listas esperadas salen de
 * docs/permisos-por-rol.md: si cambia la política, cambian aquí a propósito.
 */
class PermisosTest {

    // ---------------------------------------------------------------- menú de cada rol

    @Test
    fun `el administrador ve todas las secciones de trabajo`() {
        assertEquals(
            listOf(
                Opcion.USUARIOS, Opcion.PRODUCTOS_E_INVENTARIO, Opcion.MENU, Opcion.MESAS_Y_COMANDAS, Opcion.COCINA,
                Opcion.COBROS, Opcion.CAJA, Opcion.SOLICITUDES_RETIRO, Opcion.CLIENTES,
                Opcion.RECOMPENSAS_Y_PROMOCIONES,
            ),
            opcionesPara(Rol.ADMINISTRADOR),
        )
    }

    @Test
    fun `el cajero ve cobros pedidos caja y solicitudes de retiro`() {
        assertEquals(
            listOf(Opcion.COBROS, Opcion.PEDIDOS, Opcion.CAJA, Opcion.SOLICITUDES_RETIRO),
            opcionesPara(Rol.CAJERO),
        )
    }

    @Test
    fun `el mesero ve mesas y comandas menu cobros y clientes`() {
        assertEquals(
            listOf(Opcion.MESAS_Y_COMANDAS, Opcion.MENU, Opcion.COBROS, Opcion.CLIENTES),
            opcionesPara(Rol.MESERO),
        )
    }

    @Test
    fun `el cocinero solo ve cocina`() {
        assertEquals(listOf(Opcion.COCINA), opcionesPara(Rol.COCINERO))
    }

    @Test
    fun `el cliente ve el menu sus puntos las recompensas y sus datos`() {
        assertEquals(
            listOf(Opcion.MENU, Opcion.MIS_PUNTOS, Opcion.RECOMPENSAS_Y_PROMOCIONES, Opcion.MIS_DATOS),
            opcionesPara(Rol.CLIENTE),
        )
    }

    @Test
    fun `el menu lo ven administrador mesero y cliente pero no cajero ni cocinero`() {
        // GET /api/menu del backend (PoliticaPermisos, RF-11).
        Rol.entries.forEach { rol ->
            val esperado = rol in setOf(Rol.ADMINISTRADOR, Rol.MESERO, Rol.CLIENTE)
            assertEquals(rol.name, esperado, puedeVer(rol, Opcion.MENU))
            assertEquals(rol.name, esperado, puede(rol, Accion.VER_MENU))
        }
    }

    @Test
    fun `solo el administrador ve usuarios`() {
        Rol.entries.forEach { rol ->
            assertEquals(rol.name, rol == Rol.ADMINISTRADOR, puedeVer(rol, Opcion.USUARIOS))
        }
    }

    // ---------------------------------------------------------------- acciones (botones)

    @Test
    fun `acciones exclusivas de un rol segun los requerimientos`() {
        val exclusivas = mapOf(
            Accion.COBRAR_EFECTIVO to Rol.CAJERO, // RF-29
            Accion.CAMBIAR_ESTADO_PREPARACION to Rol.COCINERO, // RF-25
            Accion.CREAR_COMANDA to Rol.MESERO, // RF-15
            Accion.CERRAR_CAJA to Rol.CAJERO, // RF-44
            Accion.DECIDIR_RETIRO to Rol.ADMINISTRADOR, // RF-36
            Accion.CREAR_MESA to Rol.ADMINISTRADOR, // RF-64
            Accion.VER_SALDOS to Rol.ADMINISTRADOR, // RF-39
            Accion.REGISTRAR_INGRESO to Rol.ADMINISTRADOR, // RF-32
            Accion.REGISTRAR_RETIRO to Rol.ADMINISTRADOR, // RF-33
        )
        // El administrador puede además hacer lo de los demás roles (decisión del equipo).
        exclusivas.forEach { (accion, unico) ->
            Rol.entries.forEach { rol ->
                assertEquals("$accion / $rol", rol == unico || rol == Rol.ADMINISTRADOR, puede(rol, accion))
            }
        }
    }

    @Test
    fun `el aviso de comanda lista es del mesero y del administrador`() {
        Rol.entries.forEach { rol ->
            assertEquals(rol.name, rol == Rol.MESERO || rol == Rol.ADMINISTRADOR, puede(rol, Accion.RECIBIR_AVISO_COMANDA_LISTA))
        }
    }

    @Test
    fun `el cambio de estado de preparacion es de cocinero y administrador`() {
        Rol.entries.forEach { rol ->
            val esperado = rol == Rol.COCINERO || rol == Rol.ADMINISTRADOR
            assertEquals(rol.name, esperado, puede(rol, Accion.CAMBIAR_ESTADO_PREPARACION))
        }
    }

    @Test
    fun `el mapa de mesas lo ven administrador y mesero pero solo el administrador crea mesas`() {
        Rol.entries.forEach { rol ->
            assertEquals(rol.name, rol == Rol.ADMINISTRADOR || rol == Rol.MESERO, puede(rol, Accion.VER_MESAS))
            assertEquals(rol.name, rol == Rol.ADMINISTRADOR, puede(rol, Accion.CREAR_MESA))
        }
    }

    @Test
    fun `los puntos y los datos de un cliente son solo del cliente`() {
        Rol.entries.forEach { rol ->
            SOLO_CLIENTE.forEach { assertEquals("$it / $rol", rol == Rol.CLIENTE, puede(rol, it)) }
        }
    }

    @Test
    fun `el administrador puede hacer todo lo que hace cualquier otro rol salvo lo propio del cliente`() {
        Accion.entries.filter { it !in SOLO_CLIENTE }.forEach { accion ->
            assertTrue("ADMINISTRADOR / $accion", puede(Rol.ADMINISTRADOR, accion))
        }
        SOLO_CLIENTE.forEach { assertFalse(puede(Rol.ADMINISTRADOR, it)) }
    }

    // ---------------------------------------------------------------- coherencia

    @Test
    fun `cada opcion del menu de un rol tiene al menos una accion que ese rol puede hacer`() {
        Rol.entries.forEach { rol ->
            opcionesPara(rol).forEach { opcion ->
                assertTrue("$rol ve $opcion pero no puede hacer nada ahí", opcion.acciones.any { puede(rol, it) })
            }
        }
    }

    @Test
    fun `toda accion permitida a un rol se alcanza desde alguna opcion de su menu`() {
        Rol.entries.forEach { rol ->
            Accion.entries.filter { puede(rol, it) }.forEach { accion ->
                assertTrue(
                    "$rol puede $accion pero ninguna opción de su menú la incluye",
                    opcionesPara(rol).any { accion in it.acciones },
                )
            }
        }
    }

    @Test
    fun `todos los roles tienen al menos una opcion`() {
        Rol.entries.forEach { rol -> assertTrue(rol.name, opcionesPara(rol).isNotEmpty()) }
    }

    private companion object {
        val SOLO_CLIENTE = setOf(Accion.VER_MIS_PUNTOS, Accion.ELIMINAR_MIS_DATOS)
    }
}
