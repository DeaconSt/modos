# Informe de la fase 2: contador en modo observación (2026-12-02)

Versión 3.3 (`versionCode` 6), rama `fase-2/contador`. Probado en la AGS3-W09 (Android 10 / EMUI 10.1) con TikTok (`com.zhiliaoapp.musically`) como app observada de prueba y la sonda de la fase 0 registrando como referencia independiente.

## Qué se hizo

| Pieza | Detalle |
|---|---|
| Motor (`engine/`) | `EventoUso` (tipos propios), `Cursor` (`>=` y borde por clave `ts\|tipo\|paquete\|clase`), `ReconstructorSesiones` (BUSINESS_RULES §5) y `Lote`. 34 pruebas en verde |
| `limites.db` v2 | `observada`, `sesion_abierta` (con `pausa_wall`, para un `PAUSED` aún dentro del margen de 1 s), `intervalo` (solo se añade; `UNIQUE(paquete, inicio_wall)` como defensa extra) y claves de cursor y latido en `meta` |
| `ContadorLimites` | Hilo `limites` del servicio, solo con `Funciones.LIMITES`; arranca y se para al cambiar el interruptor. Cada 5 s, una transacción; latido cada 15 s con una observada en primer plano. Respaldo de reinicio sin `DEVICE_STARTUP`: lo abierto antes del arranque se cierra en el latido |
| `Rescate` | `OBSERVAR -e paquetes a,b` (sustituye la lista; las nuevas cuentan desde el alta) y `ESTADO` con hoy, total, nº de sesiones y sesión abierta. Cada sesión cerrada queda en el diagnóstico como `SESION` |

Decisiones de implementación: el reconstructor sigue a todos los paquetes pero solo emite los observados, recortados a su alta (así una app que ya estaba abierta al añadirla cuenta desde el alta). Al reactivar `limites`, el contador recupera desde el cursor.

## Resultados en la tablet

Comparación con los eventos del sistema registrados por la sonda: coincidencia al milisegundo en todos los casos con `PAUSED` o pantalla apagada.

| # | Escenario | Modos | Criterio |
|---|---|---|---|
| E1 | 120 s | 120,8 s (`PAUSA`) | ✅ |
| E2 | 60 + 60 s con pausa de 30 s | 61,3 + 61,4 s; la pausa no cuenta | ✅ |
| E3 | 30 s, pantalla apagada 60 s, 45 s | 31,5 s (`PANTALLA`, antes del `PAUSED` 0,3 s posterior) + 46,3 s | ✅ |
| E4 | Cambio de actividad dentro de la app | La versión actual de TikTok ya no cambia de actividad al abrir perfil o buscador (son fragmentos de `MainActivity`). Se hizo con Ajustes (`com.android.settings`, observada temporalmente): `HWSettings` → `WifiSettings` → `DisplaySettings` → atrás, huecos de 4–16 ms → **una** sesión de 58,0 s | ✅ |
| E6 | `am crash com.gordillo.modos` con la app abierta | El sistema reinicia el servicio (`START_STICKY`) en ~4 s; sesión de 92,2 s, igual que sin interrupción | ✅ |
| E7 | `adb reboot` con la app abierta | Cierre `LATIDO` a los 48,2 s, 2,6 s después de lanzar el reinicio y antes del apagado real: nunca más que el real, error < 15 s. El contador vuelve solo tras `BOOT_COMPLETED` | ✅ |

## Regresión R

| ID | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.3-fase2.txt` idéntico a `v3.2-fase1b.txt` (ignorando brillo automático y temperatura), con `limites` encendido |
| R6 | Juego automático (Calendario como juego temporal): entra en juego, sobrevive a `am crash` (reinicio con `modo=juego`) y vuelve a ahorro al salir. Ajustes restaurados después (automático apagado, sin juegos, brillo manual 235, rotación automática desactivada) |
| R10 | El cierre de GBox se lanza ~32 s después de salir (`cerrados 9 paquetes`). Siguen vivos `com.gbox.android` y `:server`, que tienen servicios propios en marcha y `killBackgroundProcesses` no cierra. Código sin cambios respecto a la 3.2 |
| R12 | Arranque tras reiniciar: servicio y contador vuelven solos |
| R13 | Actualizar desde Descargas conserva preferencias y permisos; `limites.db` migra de 1 a 2 |
| R14 | PSS en reposo 40,1 MB frente a 39,0 MB de la 3.2 (+2,8 %). CPU en reposo con la pantalla encendida: 0,29 % de un núcleo con `limites` encendido frente a 0,06 % apagado (35 y 7 ticks en 120 s) |
| R5, R11 | Visuales: pendientes del usuario |

## Pendiente

- E5 (ventana flotante y pantalla dividida) y E8 (cambio de hora): sin datos; siguen pendientes del usuario. Con un salto del reloj de pared, el respaldo de reinicio puede cerrar antes de tiempo una sesión abierta (cuenta de menos, nunca de más).
- La regresión se hizo con `limites` encendido; con `limites` apagado el contador no crea su hilo.
- Posible mejora de coste: consultar con menos frecuencia con la pantalla apagada (no hay nada en primer plano).
