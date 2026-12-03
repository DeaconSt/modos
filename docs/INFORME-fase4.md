# Informe de la fase 4: hábitos y desbloqueo (2026-12-03)

Versión 3.5 (`versionCode` 9), rama `fase-4/habitos` (desde `fase-3/ciclos`). El usuario confirmó las decisiones D12–D18 antes de empezar (BUSINESS_RULES §8). Se probó en la AGS3-W09 en modo de pruebas, con esta configuración:

- **TikTok:** límite de 1 min, espera de 10 min, reglas Calendario 60 s y Ajustes 30 s.
- **Galería** (`com.huawei.photos`): límite de 30 s, espera de 10 min, regla Calendario 30 s.

La sonda de la fase 0 sirvió de referencia independiente.

## Qué se hizo

| Pieza | Detalle |
|---|---|
| Motor (`engine/`) | `Ciclo` guarda el progreso por hábito y las reglas ya anunciadas. `MotorCiclos` aplica los tramos de hábito solo dentro de [bloqueo, fin de la espera) y desbloquea en el instante calculado en que se cumple la última regla (D12). Un tramo suma a todas las apps bloqueadas que usan ese hábito, y cada regla avanza por separado. Las sesiones cerradas confirman progreso; la abierta solo puede anunciar la regla o desbloquear. Transición nueva `REGLA_CUMPLIDA`; el desbloqueo indica `causa=espera` o `causa=habitos`. `Configuracion.avisoReglas` implementa D16. 70 pruebas en verde (13 nuevas) |
| Orden | El contador pasa al motor las sesiones de restringidas y de hábitos mezcladas por hora de inicio, para que cada tramo caiga antes del bloqueo, durante él o en el ciclo nuevo (D18) |
| Contador | Reconstruye también los hábitos de las reglas congeladas de todos los ciclos, para no perderlos si el bloqueo y el hábito llegan en el mismo lote (D17). Un hábito solo acelera la cadencia a 5 s y escribe latidos cuando su restringida está bloqueada. El instante desde el que cuenta un hábito nunca avanza mientras siga contado |
| `limites.db` v4 | `ciclo.progreso` y `ciclo.cumplidas`, en la misma transacción que el resto |
| Visible | Notificaciones «Calendario cumplido para TikTok — Falta: Ajustes 1 min» y «TikTok vuelve a estar disponible — Hábitos cumplidos / Espera cumplida» (D13). `ESTADO` y `LimitesActivity` muestran el progreso por regla. El bloqueo sigue siendo simulado |
| `Rescate` | `RESTRINGIR … -e reglas h1=ms,h2=ms` da de alta la app con sus reglas en un solo cambio. Antes el contador creaba el primer ciclo sin reglas, porque se añadían después y por D4 valían desde el ciclo siguiente |

## Resultados en la tablet

| # | Prueba | Resultado |
|---|---|---|
| H3 | Ejemplo 5: Calendario 16 s antes de que TikTok se bloquee | No cuenta: la regla se cumple a los 60 s exactos de la sesión posterior al bloqueo (`…077387` + 60 000 = `…137387`) ✅ |
| H1 | Ejemplo 3: Calendario 65 s y luego Ajustes 40 s | Regla de Calendario cumplida en `…137387`, con el aviso «falta Ajustes 30 s». El desbloqueo por hábitos llega en `…176321`, a los 30 000 ms del inicio de Ajustes (`…146321`, que la sonda confirma), con Ajustes aún abierto (D12) y unos 8 min antes de que acabara la espera ✅ |
| H2 | Ejemplo 4: Galería y TikTok bloqueadas; Calendario 40,9 s | Galería se desbloquea en `…668722`, a los 30 s exactos de Calendario. TikTok sigue bloqueada con Calendario 40,9/60 s y Ajustes 0/30 s ✅ |
| H4 | `am crash` con Ajustes abierto, a los 10 s | El servicio vuelve en 4 s. La regla de Calendario se cumple en `…733065` (40,939 + 19,061 = 60 s) y el desbloqueo llega en `…773680` = inicio de Ajustes + 30 000 ms (la sonda da 19 ms de diferencia) ✅ |
| H5 | Reinicio con Calendario abierto unos 33 s | La sesión se cierra en el último latido: cuentan 22,8 s y se pierden unos 10 s, dentro de los 15 s de D17. La espera sigue corriendo durante el reinicio (455,8 s restantes, lo esperado). Después, 37,2 s más de Calendario completan los 60 s, y 30 s de Ajustes desbloquean de forma exacta (`…135528`) ✅ |

Detecciones: entre 0,4 s y 5 s después del instante calculado.

**Incidencia corregida durante las pruebas.** En H1, al desbloquearse TikTok, la sesión de Ajustes quedó registrada en `intervalo` desde el desbloqueo y no desde su inicio real. El motor no se vio afectado. La causa era que el instante desde el que cuenta cada hábito avanzaba con el ciclo nuevo. Se corrigió para que no avance, y en H2–H5 las sesiones de hábito ya quedan enteras.

## Regresión R

| ID | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.5-fase4.txt` igual a `v3.4.1-fase3.txt`, salvo el filtro de luz azul inicial (0 en vez de 3), que los modos conservan como antes ✅ |
| R6, R10 | Sin repetir: `Modes` y el hilo `monitor` no han cambiado desde la 3.3 |
| R12, R13 | Tres actualizaciones desde Descargas (3.5, 3.5b, 3.5c) y cuatro reinicios. El servicio y el contador vuelven solos, se conservan datos y permisos, y `limites.db` migra de la versión 3 a la 4 ✅ |
| R14 | Proceso recién reiniciado, pantalla encendida, en reposo. Memoria: 7,85 MB con el contador apagado y 8,0 MB encendido (**+1,9 %**). CPU en 300 s, apagado frente a encendido: 24 / 22 y 21 / 21 ticks, sin diferencia medible. Una primera pareja dio 28 / 40, pero las dos repeticiones mostraron que era ruido ✅ |
| R5, R11 | Visuales: pendientes del usuario |

## Pendiente y observaciones

- Tras cada reinicio la rotación automática aparece activada (otra vez en H5). Se restauró a 0. El origen sigue sin identificar, pero ya está claro que coincide con los reinicios.
- El diálogo «Usar USB para» es una ventana sobre el escritorio, no una actividad de Ajustes, así que no cuenta como hábito.
- E5 (ventana flotante) y E8 (salto de hora) siguen pendientes del usuario.
- El estado al terminar: restringidas y hábitos de prueba retirados; `limites` activo y TikTok observado. Modo ahorro, rotación automática desactivada y `stay_on_while_plugged_in` en 0. El brillo manual estaba en 34 al empezar las pruebas de hoy (antes era 235) y se dejó así.
