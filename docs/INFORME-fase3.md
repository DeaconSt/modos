# Informe de la fase 3: ciclos por app con bloqueo simulado (2026-12-02)

Versión 3.4 (`versionCode` 7), rama `fase-3/ciclos`. Decisiones D2–D11 confirmadas por el usuario antes de empezar (BUSINESS_RULES §8). Probado en la AGS3-W09 (Android 10 / EMUI 10.1) en modo de pruebas: TikTok (límite 1 min, espera 3 min) y Ajustes (`com.android.settings`, 1,5 min / 2 min) como apps restringidas de prueba, con la sonda de la fase 0 como referencia independiente.

## Qué se hizo

| Pieza | Detalle |
|---|---|
| Motor (`engine/`) | `MotorCiclos` (BUSINESS_RULES §2, §4, §6), `Ciclo`, `ConfigRestringida`, `Transicion`, `Reloj` y `Configuracion` (validación). 53 pruebas en verde |
| Bloqueo | En el instante **calculado** (inicio del tramo + lo que faltaba). El uso por encima del límite no pasa al ciclo siguiente |
| Sesión abierta | El contador pasa al motor las sesiones cerradas (confirman consumo) y la abierta (solo puede dar el aviso o el bloqueo). Así el límite se detecta con la sesión en curso y nada se cuenta dos veces |
| Espera | Dentro de un arranque, con `elapsedRealtime` (un cambio de hora no la adelanta). Entre arranques: lo corrido hasta la última lectura guardada (pulso) + el tiempo apagado por reloj de pared (D3) |
| Configuración | Deseada (`restringida`, `habito`, `regla`) y congelada por ciclo; los cambios valen en el siguiente ciclo (D4). Durante un bloqueo se rechaza quitar la app, bajar o quitar objetivos y quitar un hábito en uso. Una app no puede ser restringida y hábito a la vez. Alta sin uso anterior (D5) |
| Aviso (D11) | A los 2 min del límite, o a la mitad si el límite es menor (para poder probar con 1 min) |
| `limites.db` v3 | `restringida`, `habito`, `regla`, `ciclo`, `transicion` (solo se añade) y `pulso_*` en `meta`. Todo en la misma transacción que el contador |
| Visible | Notificaciones "Quedan 2 minutos", "se habría bloqueado" y "vuelve a estar disponible"; `LimitesActivity` (técnica, solo lectura, abrible por ADB o desde el aviso) |
| `Rescate` | `RESTRINGIR`, `QUITAR`, `HABITO`, `QUITAR_HABITO`, `REGLA`; `ESTADO` con ciclos y últimas transiciones |

Pruebas del motor (BUSINESS_RULES §7): ejemplos 1, 2, 6, 7 y 8, más aviso, sesión abierta, salto de hora, reinicio durante la espera (con y sin lectura previa), bloqueo en un arranque anterior, D4, D5, baja, exclusión restringida/hábito y uso que sigue tras el desbloqueo.

## Resultados en la tablet

| # | Prueba | Resultado |
|---|---|---|
| P1 | Ejemplo 1 + aviso: TikTok 21,05 s, pausa, 55 s | Aviso a los 30 s acumulados (`…840305`) y bloqueo exacto a los 60 s (`…870305`), detectados en 4–5 s. Ajustes sigue DISPONIBLE con 0 s ✅ |
| P2 | Ejemplo 7 y D4 durante el bloqueo | Rechazados: quitar la app, bajar el objetivo, quitar la regla y quitar el hábito en uso. Aceptados para el ciclo siguiente: subir el objetivo y cambiar el límite. TikTok como hábito: rechazado (es restringida) ✅ |
| P3 | `am crash` durante la espera | Servicio reiniciado en ~6 s; desbloqueo exacto a los 3 min (`…050305`); el ciclo 2 empieza con la configuración nueva (límite 120 s, regla) ✅ |
| P4 | Ejemplo 8 (contador parado al cruzar el límite) y uso a través del bloqueo | Con `limites` apagado de 60 s a 100 s, el bloqueo se fija igual en inicio + 90 s (`…215043`, detectado 10 s después de reactivar). Una sesión de 236 s cuenta 90 s en el ciclo 1, nada durante los 120 s de bloqueo y 26,1 s en el ciclo 2 (lo usado tras el desbloqueo exacto `…335043`) ✅ |
| P5 | Reinicio durante la espera (D3) | Bloqueo `…453191`; reinicio 13 s después; desbloqueo en `…573190` (1 ms de redondeo frente a bloqueo + 120 s) ✅ |
| — | Pantalla técnica | Muestra ciclos, consumo, restante, reglas, hábitos, cursor, pulso y transiciones ✅ |

Incidencia de método: en el primer intento de P3 la pantalla se apagó por el tiempo de apagado del modo ahorro (2 min) y TikTok solo estuvo 0,5 s en primer plano detrás del bloqueo de pantalla; se repitió con Ajustes y `stay_on_while_plugged_in` activado temporalmente (restaurado a 0).

## Regresión R

| ID | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.4-fase3.txt` idéntico a `v3.3-fase2.txt` (ignorando brillo y temperatura) |
| R6, R10 | Sin repetir: `Modes` y el hilo `monitor` de `MonitorService` no cambian desde la 3.3, donde pasaron |
| R12, R13 | Dos reinicios: servicio y contador vuelven solos; actualización desde Descargas conserva datos y permisos; `limites.db` migra de 2 a 3 |
| R14 | Proceso limpio (solo el servicio): PSS 9,5 MB con `limites` encendido frente a 8,7 MB apagado (+0,8 MB, +9 %: SQLite y el motor cargados). CPU en reposo con pantalla encendida: 39 ticks en 120 s (0,33 % de un núcleo) frente a 35 en la 3.3 |
| R5, R11 | Visuales: pendientes del usuario |

## 3.4.1: coste en reposo (R14)

Con la 3.4 el contador quedaba por encima del 5 % en reposo. El usuario pidió reducirlo ("la app debe funcionar muy óptimamente siempre"). Versión 3.4.1 (`versionCode` 8):

| Cambio | Antes (3.4) | Ahora (3.4.1) |
|---|---|---|
| Lecturas de `limites.db` | ~10 en cada consulta | Ninguna en reposo: el estado vive en memoria y se recarga solo al arrancar, tras un cambio de configuración (`ControlLimites` avisa al contador dentro del cerrojo) o tras un fallo |
| Escrituras | Solo si algo cambia | Igual |
| Cadencia (`engine.Cadencia`, 4 pruebas nuevas, 57 en total) | 5 s siempre, también con la pantalla apagada | 5 s con una app contada delante; 15 s en reposo con la pantalla encendida, adelantada si a un ciclo le falta menos para el aviso o el bloqueo; con la pantalla apagada nada, salvo para cerrar una sesión abierta o desbloquear a su hora |
| Conexión SQLite | Abierta siempre | Se cierra tras 60 s sin uso y al no quedar consultas; todos los accesos a la base van bajo el cerrojo |
| Pulso del reloj | Cada escritura y cada 60 s con un bloqueo | Cada escritura, al apagar la pantalla, al apagar la tablet (`ACTION_SHUTDOWN`) y cada 5 min con un bloqueo. Un pulso más viejo no resta espera (el hueco se cubre con el reloj de pared), solo deja ese hueco expuesto a un cambio de hora |
| Número de arranque | Se leía en cada consulta | Se lee una vez por proceso |

Lo que se cuenta no cambia: las sesiones salen de las marcas de tiempo de los eventos. La cadencia solo cambia el retraso de detección.

Resultados en la tablet (proceso recién reiniciado, pantalla encendida, nada contado delante, misma sesión de medida):

| Medida | Contador apagado | Contador encendido |
|---|---|---|
| PSS | 7,07 MB | 7,27–7,30 MB (**+3 %**; la 3.4 daba +9 %) |
| CPU, 300 s seguidos | 18 ticks | 22 ticks (+0,013 % de un núcleo; la 3.4 añadía ~10 ticks por cada 300 s) |
| CPU, 300 s con la pantalla apagada | — | 26 ticks, sin consultas del contador |

La diferencia de CPU que queda (unos 4 ticks en 5 min) es menor que la variación de la medida: el mismo caso dio 38 ticks en otra ventana, con la carga media de la tablet en 23.

Repetidas con la 3.4.1:
- **P1:** sesión de 22,1 s, pausa y 55 s más. Aviso a los 30 s acumulados (`…151740`) y bloqueo exacto a los 60 s (`…181740`), detectados en 3,5 s ✅
- **P5:** reinicio 40 s después del bloqueo. El servicio vuelve solo y detecta el cambio de arranque. Desbloqueo en `…361740`, exactamente bloqueo + 180 000 ms, detectado en 0,1 s ✅

- **Regresión:** `pruebas/resultados/v3.4.1-fase3.txt` es igual a `v3.4-fase3.txt`, salvo la rotación y el filtro de luz azul iniciales, que los modos conservan en cada etapa como antes. Era 3 por la programación nocturna de EMUI; se devolvió a 3 tras la prueba. El primer intento se cortó porque el diálogo «Usar USB para» tapaba la pantalla tras el reinicio de P5 ✅

## Pendiente y observaciones

- La **rotación automática** apareció activada antes de la regresión (tras dos reinicios) y otra vez tras el reinicio de P5 con la 3.4.1; se restauró a 0. Igual que en la fase 2: origen sin identificar, aunque coincide con los reinicios.
- E5 y E8 siguen pendientes del usuario. Un salto del reloj de pared **con la tablet apagada** sí afecta a la espera (entre arranques solo hay reloj de pared).
- El estado al terminar: restricciones de prueba retiradas (sin restringidas ni hábitos), `limites` activo y TikTok observado.
