# Informe provisional de la fase 0 (2026-12-02)

Pruebas hechas con la app sonda (`poc/sonda`) en la AGS3-W09, Android 10 / EMUI 10.1. Registros en `C:\repos\modos-tablet-respaldo\poc\`.
TikTok (`com.zhiliaoapp.musically`) se usó solo como app de prueba: el diseño es genérico para cualquier lista de apps restringidas.

**Pendiente para cerrar la fase:** E5 (ventana flotante y pantalla dividida), E8 (cambio de hora) y revisar el registro de 24 h (E10/A7).

## PoC-1: eventos de uso

| # | Resultado |
|---|---|
| E1 | 120 s de uso → 122,6 s entre `RESUMED` y `PAUSED` (incluye la latencia de ADB) |
| E2 | 60 + 60 s con pausa de 30 s → 61,6 + 61,4 s; la pausa no cuenta |
| E3 | Al apagar la pantalla: `SCREEN_NON_INTERACTIVE` y `ACTIVITY_PAUSED` 0,3 s después. No vuelve `RESUMED` hasta desbloquear |
| E4 | Cambio de actividad dentro de la app: `PAUSED(A)` → `RESUMED(B)` con 11–14 ms de hueco |
| E6 | Al matar la sonda no hay `onDestroy` ni reinicio `STICKY`; al volver se recuperan los eventos de forma retroactiva (72,2 s) |
| E7 | Al reiniciar con la app abierta **no** quedan `PAUSED` ni `DEVICE_SHUTDOWN`; sí `DEVICE_STARTUP` |
| E9 | Retención ≥ 10 días (8.112 eventos desde el 23-11) |
| General | Sin eventos tardíos ni duplicados; retraso de entrega ≤ 5 s (intervalo de consulta) |

**Reglas para el contador (fase 2):**
1. Contar por paquete: en primer plano mientras alguna de sus actividades esté en `RESUMED`; tolerar huecos < 1 s entre actividades.
2. Cerrar sesión en `PAUSED`; `SCREEN_NON_INTERACTIVE` como respaldo.
3. Sesión abierta al reiniciar: cerrarla en el último latido propio guardado (cada 15 s mientras haya una app restringida en pantalla), nunca en `DEVICE_STARTUP`.
4. Cursor con `>=` y descarte de duplicados en el borde (validado en la sonda).

## PoC-2: accesibilidad y bloqueo

| # | Resultado |
|---|---|
| A1 | Activar la accesibilidad escribiendo `Settings.Secure` funciona sin aviso de EMUI; conectada en 49 ms |
| A2 | Bloqueo con actividad: 93–192 ms. Si el usuario pulsó Inicio hace < 5 s, Android **retrasa** la actividad (9 s observados), aunque la app sí sale con `GLOBAL_ACTION_HOME` en 0,6 s |
| A3 | Superposición de accesibilidad (`TYPE_ACCESSIBILITY_OVERLAY`): 210 ms, y 685 ms justo tras Inicio. No le afecta el retraso de A2 |
| A4 | Abrir actividad desde el servicio en segundo plano: 126 ms |
| A5 | Forzar la detención borra la app de `enabled_accessibility_services` y pone `accessibility_enabled=0` |
| A6 | Tras reiniciar, EMUI solo entrega `BOOT_COMPLETED` si la app está en *Inicio de aplicaciones → Gestionar manualmente* con los tres interruptores activados. Con "Gestionar automáticamente" ni Modos ni la sonda arrancaron. La accesibilidad la vincula el sistema al arrancar (2 s), antes que `BOOT_COMPLETED` (26–35 s) |
| A8 | El receptor protegido por `WRITE_SECURE_SETTINGS` funciona como rescate por ADB |

**Decisiones de diseño:**
1. Bloqueo (fase 5): `GLOBAL_ACTION_HOME` + superposición de accesibilidad inmediata; la actividad de bloqueo es solo informativa.
2. Arranque: el servicio de accesibilidad arranca el servicio en primer plano en `onServiceConnected`; `BootReceiver` queda de respaldo.
3. Requisito de instalación: Modos en gestión manual con los tres interruptores (README y regresión R12).
4. Forzar la detención desactiva todo hasta abrir Modos: solo lo evita Device Owner (decisión D1).
5. Apps de GBox: aparecen como `com.gbox.android` con actividades genéricas; restringir una app concreta de GBox requeriría identificarla por la ventana (fuera del alcance inicial).

## Hallazgo sobre la app actual

Tras uno de los reinicios Modos no arrancó (estaba en "Gestionar automáticamente"). Además, `BootReceiver` no escucha `MY_PACKAGE_REPLACED`, así que tras actualizar el APK el servicio probablemente no vuelve hasta abrir la app (se comprobará en la fase 1A).
