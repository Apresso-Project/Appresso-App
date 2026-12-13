# Pago por transferencia con QR — Appresso

Contrato del entregable **6.2.1** (RF-30, RF-40, RF-41, RF-43). Depende de [6.1.1](api-pagos.md), que ya registra el pago, bloquea la doble confirmación y separa los saldos. Este entregable agrega el QR del establecimiento y su pantalla.

El código está en `backend/src/main/java/com/appresso/backend/caja/` (`QrPagoController`, `QrPagoService`) y en `android/app/src/main/java/com/appresso/app/ui/pagos/` (`QrTransferencia.kt`). Las pruebas están en `QrTransferenciaTest` (backend), `QrPagoRepositoryRemotoTest` y `PagoViewModelQrTest` (Android).

## Flujo

1. El cliente pide pagar por transferencia. En «Cobros», el mesero, el cajero o el administrador abre la comanda (`LISTA`) y elige **Transferencia**. Al mesero ya le aparece elegida.
2. La app muestra el QR del establecimiento sobre fondo blanco, a todo el ancho (hasta 360 dp), con margen blanco y el brillo de la pantalla al máximo. El cliente lo escanea con la app de su banco.
3. El cliente muestra el comprobante. Quien cobra revisa el valor y la cuenta de destino y pulsa **Confirmar pago**. La pregunta «¿Confirmar pago por Transferencia?» recuerda que debe haber verificado el comprobante.
4. Se envía `POST /api/pagos/transferencia` ([api-pagos.md](api-pagos.md#confirmar-un-pago)). Solo entonces se crea el pago y se suma al saldo de transferencias, una vez.

**Ver el QR no crea ningún registro ni cambia ningún saldo.** No hay pasarela de pagos: la verificación del comprobante es visual y manual.

## Imagen fija incluida en el APK

Guarda el PNG oficial de la cuenta del establecimiento en `android/app/src/main/assets/qr_pago.png` y vuelve a compilar el APK. Cobros muestra esa imagen directamente al elegir **Transferencia**, con el mismo límite de 2 MB. Para cambiarla, reemplaza el PNG y vuelve a distribuir el APK.

Las compilaciones que no incluyen el PNG siguen usando la configuración del backend descrita a continuación.

## Consultar el QR

`GET /api/caja/qr`. Pueden usarlo el mesero, el cajero y el administrador. El cocinero y el cliente reciben 403 y sin sesión responde 401.

Respuesta **200**:

```json
{ "configurado": true, "nombreEstablecimiento": "CaffeBar", "qrPagoUrl": "https://caffebar.example/qr-pago.png" }
```

Si el administrador aún no lo registró, la respuesta es **200** con `configurado: false` y `qrPagoUrl: null`. La app muestra «Falta configurar el QR de pago. Pide al administrador que lo registre.» y un botón para volver a consultar. Sin QR se puede confirmar igual una transferencia ya verificada.

La imagen se descarga desde `qrPagoUrl` con un cliente HTTP **sin el token** de la sesión, porque puede estar en otro servidor. Solo se aceptan direcciones `https://`, redirecciones que mantienen HTTPS y archivos de hasta 2 MB. Si la imagen no carga, la app lo indica y permite reintentar.

## Configurar el QR

`PUT /api/caja/qr`. Solo el administrador. Los demás roles reciben 403.

```json
{ "nombre": "CaffeBar", "qrPagoUrl": "https://caffebar.example/qr-pago.png" }
```

- Responde **200** con el mismo formato de `GET`. Reemplaza la única fila de `configuracion_establecimiento` y deja un registro de auditoría `QR_PAGO_CONFIGURADO`.
- **400** `Revisa los datos ingresados.` con `campos.nombre` o `campos.qrPagoUrl` si falta un dato, si supera 120 o 500 caracteres o si la dirección no empieza por `https://`. Una imagen sin cifrar se podría cambiar en la red por el QR de otra cuenta y desviar los pagos.
- La imagen debe ser el QR que entrega el banco para recibir transferencias (PNG, JPEG o WebP). Conviene recortarla al código y su margen blanco.

```bash
curl -X PUT http://localhost:8080/api/caja/qr \
  -H "Authorization: Bearer $TOKEN_ADMIN" -H "Content-Type: application/json" \
  -d '{"nombre":"CaffeBar","qrPagoUrl":"https://caffebar.example/qr-pago.png"}'
```

La app todavía no tiene una pantalla para configurarlo. Por ahora el administrador usa esta ruta.

## Criterios de aceptación y cómo se verifican

| Criterio | Verificación |
|---|---|
| El QR se muestra al pedir pago por transferencia | `PagoViewModelQrTest`: el mesero lo ve de inmediato; el cajero y el administrador al elegir transferencia |
| Es escaneable en condiciones normales de luz | Prueba en teléfono (SCRUM-155), abajo |
| Solo mesero, cajero y administrador ven el QR y el botón de confirmación | `QrTransferenciaTest` (403 para cocinero y cliente), `PoliticaPermisosTest`, `PagoViewModelQrTest` |
| Tras confirmar, el pago queda registrado | `QrTransferenciaTest.soloLaConfirmacionSumaATransferenciasUnaSolaVezYElEfectivoQuedaIgual` |
| El saldo de transferencias aumenta exactamente el valor, una sola vez | Misma prueba y `cadaTransferenciaConfirmadaSumaExactamenteSuValor` |
| Una doble confirmación se rechaza y el saldo no cambia | Misma prueba: otro intento responde 409; el reintento del mismo intento responde 200 sin sumar |
| El efectivo no cambia | Misma prueba y `verElQrNoCreaPagosNiMueveSaldos` |

## Prueba en teléfono (SCRUM-155)

Con el backend local, un administrador y un mesero de prueba:

1. Configura el QR con `PUT /api/caja/qr` usando la imagen real del banco de la cafetería.
2. Con el mesero, prepara una comanda hasta `LISTA` y ábrela en «Cobros».
3. Escanea el QR desde otro teléfono con la app del banco, en luz normal de interior y a 20–40 cm. Anota si la lectura fue inmediata.
4. Verifica que la app del banco muestre la cuenta de destino y el titular de la cafetería. No completes la transferencia si no corresponde.
5. Repite con el brillo automático del teléfono activado. La pantalla debe subir el brillo sola mientras se ve el QR y devolverlo al salir.
6. Confirma el pago. Con el administrador, revisa `GET /api/caja/saldos`: transferencias sube el total y efectivo no cambia.
7. Intenta confirmar la misma comanda desde otro teléfono: debe aparecer «Esta comanda ya fue pagada.».

Registra fecha, commit, modelo de ambos teléfonos, versión de Android, app del banco y resultado.
