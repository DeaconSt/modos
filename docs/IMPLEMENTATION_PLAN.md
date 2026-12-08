# Plan de implementación (Android)

Plan aprobado por el usuario el 2026-12-02. Cada fase va en su rama `fase-N/...`, se prueba en la tablet y se sube a GitHub; nada se fusiona con `main` sin aprobación. Al cerrar cada fase se ejecuta la regresión R (§3).

## 1. Estado

| Fase | Estado | Rama / versión |
|---|---|---|
| Respaldo B1–B6 | ✅ | `C:\repos\modos-tablet-respaldo`, etiqueta `v3.0-base` (B5, capturas de Ajustes, pendiente del usuario) |
| 0. Pruebas de concepto | ✅ salvo E5, E8 y revisión del registro de 24 h | `poc/fase0` |
| 1A. Estabilización | ✅ | `fase-1a/estabilizacion`, v3.1 |
| 1B. Infraestructura | ✅ | `fase-1b/infraestructura`, v3.2 |
| 2. Contador en modo observación | ✅ (ver [INFORME-fase2.md](INFORME-fase2.md)) | `fase-2/contador`, v3.3 |
| 3. Ciclos por app (bloqueo simulado) | ✅ (ver [INFORME-fase3.md](INFORME-fase3.md)) | `fase-3/ciclos`, v3.4 y v3.4.1 (R14) |
| 4. Hábitos y desbloqueo | ✅ (ver [INFORME-fase4.md](INFORME-fase4.md)) | `fase-4/habitos`, v3.5 |
| 5. Bloqueo real | ✅ (ver [INFORME-fase5.md](INFORME-fase5.md)) | `fase-5/bloqueo`, v3.6.2 |
| 6. Interfaz definitiva | ✅ (ver [INFORME-fase6.md](INFORME-fase6.md)) | `fase-6/interfaz`, v3.7 |
| 7. Resistencia en EMUI (72 h) | ✅ (ver [INFORME-fase7.md](INFORME-fase7.md)); P7-1 pendiente | `fase-7/resistencia`, v3.7.1 |
| 8. Cierre y entrega de la especificación para iOS | Pendiente | |

## 2. Fase 2: contador en modo observación (detalle)

**Objetivo:** medir el tiempo en primer plano de una lista de apps observadas, sin ciclos ni bloqueo, con exactitud y sin duplicados, sobreviviendo a cierres del proceso y reinicios.

**Tareas**

1. **Motor (`engine/`, Java puro, con pruebas):**
   - `EventoUso` (ts, tipo, paquete, clase) con tipos propios (no constantes de Android).
   - `ReconstructorSesiones`: estado por paquete (actividades en `RESUMED`, inicio), aplica las reglas de BUSINESS_RULES §5 (hueco < 1 s entre actividades, cierre por `PAUSED`, `SCREEN_NON_INTERACTIVE`, `DEVICE_SHUTDOWN`, cierre por último latido ante `DEVICE_STARTUP`) y emite `Intervalo`s cerrados por paquete.
   - `Cursor` con borde (`>=` + descarte de claves `ts|tipo|paquete|clase`).
   - Pruebas con las secuencias reales de la fase 0 (E1–E4, E6, E7; ver [INFORME-fase0.md](INFORME-fase0.md) y los registros en `C:\repos\modos-tablet-respaldo\poc\`).
2. **Base de datos, versión 2** (`onUpgrade` 1→2):
   - `observada(paquete PK, desde_wall)` — apps observadas en esta fase.
   - `sesion_abierta(paquete PK, inicio_wall, actividades)`.
   - `intervalo(id PK, paquete, inicio_wall, fin_wall, cierre)` — solo se añade (auditable).
   - `meta`: `cursor_ts`, `cursor_borde`, `latido_wall`, `latido_elapsed`, `latido_boot`.
3. **`ContadorLimites` (Android):** en un hilo propio `limites` del `MonitorService`, solo si `Funciones.LIMITES` está activa. Cada 5 s: `queryEvents(cursor, ahora)` → motor → **una transacción** con intervalos, sesiones abiertas y cursor. Latido cada 15 s mientras haya una observada abierta. Todo dentro de `try/catch`; un fallo se registra en `Diag` y no afecta a los modos.
4. **Control sin interfaz** (la interfaz llega en la fase 6): ampliar `Rescate` con `OBSERVAR -e paquetes a,b` y que `ESTADO` vuelque totales por paquete (hoy y total) y sesiones abiertas al diagnóstico.
5. Versión 3.3 (`versionCode` 6). README actualizado.

**Pruebas y criterios de aceptación**

- Pruebas del motor en el PC: 100 % en verde (`.\build.ps1 -pruebas`).
- En la tablet, con TikTok observado (y la sonda aún registrando como referencia independiente): repetir E1, E2, E3, E4, E6 (matar Modos con `am crash`) y E7 (reiniciar). Error ≤ 5 s + 1 % por escenario respecto a los eventos del sistema; **nunca** más que el tiempo real; el total tras matar o reiniciar es el mismo que sin interrupción (salvo ≤ 15 s en E7).
- Con `limites` apagado, la app se comporta exactamente como la 3.2.
- Regresión R1–R14 en verde.

**Riesgos:** casos de borde de EMUI aún sin datos (E5 ventana flotante/pantalla dividida, E8 cambio de hora): si el usuario los hace antes, incorporar sus resultados; si no, dejarlos como pruebas pendientes en el informe de la fase.

## 3. Regresión R (al cerrar cada fase)

| ID | Comprobación | Cómo |
|---|---|---|
| R1–R4, R7, R8, R9 (notificación) | Modos, superposición, botón del panel | `.\pruebas\regresion.ps1 -Salida pruebas\resultados\<version>.txt` y comparar con la versión anterior (ignorar brillo automático y temperatura) |
| R5 | Liberar RAM | Visual en la app |
| R6 | Juego automático, también tras `adb shell am crash com.gordillo.modos` | Activar temporalmente `Modo juego automatico` + un juego y **restaurar después** (el usuario los tiene apagados) |
| R10 | Cierre de GBox | Abrir una app de GBox, salir y comprobar procesos a los 40 s |
| R11 | Ajustes guardan | Visual |
| R12 | Arranque tras reiniciar | `adb reboot`, comprobar servicio y diagnóstico |
| R13 | Actualizar conserva datos y permisos | Tras instalar desde Descargas |
| R14 | Coste en reposo | `dumpsys meminfo` / `batterystats` |

## 4. Fases siguientes (resumen)

- **3. Ciclos por app:** `MotorCiclos` (BUSINESS_RULES §2, §4, §6), tablas de configuración deseada/congelada y ciclos, pantalla técnica mínima, notificación "se habría bloqueado". Aceptación: ejemplos 1, 2, 6, 7 y 8 de BUSINESS_RULES §7 en pruebas y en la tablet (límites de 1 min y esperas de 3 min en modo de pruebas).
- **4. Hábitos:** reglas por pareja, progreso solo durante el bloqueo, desbloqueo por cualquiera de las dos condiciones. Aceptación: ejemplos 3, 4 y 5.
- **5. Bloqueo real:** `GuardianService` (accesibilidad) con `GLOBAL_ACTION_HOME` + superposición inmediata, reparación de configuración, arranque desde `onServiceConnected`, fallar cerrado (D7). Aceptación: bloqueo ≤ 1 s desde inicio, recientes, notificación, enlace y ventana flotante; rescate probado. Hecho en la 3.6: D19–D30 (BUSINESS_RULES §8), resultados en INFORME-fase5.
- **6. Interfaz definitiva:** tarjeta de límites, ajustes, pantalla de bloqueo, notificación. Hecho en la 3.7: D31–D40 (BUSINESS_RULES §8), resultados en INFORME-fase6.
- **7. Resistencia:** 72 h de uso real. Aprobada el 2026-12-03 (D41–D50): 3.7.1 con la línea `SALUD`, `pruebas/resumen-diag.ps1`, configuración real desde la app con `bloqueo` encendido, sin tocar la tablet durante el periodo salvo un `adb pull` a las 24 h. Se cerró el 2026-12-08:
  - 117 h con un solo proceso, 0 errores y 0 s contados de más;
  - coste en reposo despreciable;
  - un fallo menor, P7-1: fugas de 1 a 3,7 s al reabrir la app bloqueada. Se propone corregirlo en una 3.7.2.
- **8. Cierre:** especificación y vectores de prueba en texto para iOS.
