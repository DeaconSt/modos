# Informe de la fase 6: interfaz definitiva (2026-12-03)

Versión 3.7 (`versionCode` 13), rama `fase-6/interfaz` (desde `fase-5/bloqueo`). El usuario confirmó las decisiones D31–D40 antes de empezar (BUSINESS_RULES §8). Se probó en la AGS3-W09 con TikTok como restringida (límite de 1 min, espera de 4 min) y Calendario como hábito (objetivo de 1 min), todo dado de alta desde la propia app. Se instalaron dos compilaciones de la 3.7: la primera para las pruebas U1–U8 y la segunda con las tres correcciones que salieron de ellas (ver abajo).

## Qué se hizo

| Pieza | Detalle |
|---|---|
| Motor (`engine/`) | `Formato` (nuevo): duraciones («45 s», «25 min», «1 h 30 min»), cuenta atrás («4:05»), horas («18:40», «mañana 02:05», «05/12 18:40») y fracciones para las barras. `Configuracion.validarRangos` (D34) y `validarApagar` (D35). 84 pruebas en verde (7 nuevas en `InterfazPruebas`) |
| `TarjetaLimites` | Tarjeta «Límites de uso» en `MainActivity`, debajo de los modos (D31): hasta 4 apps con barra y consumo o «hasta las HH:mm». Lee en un hilo aparte cada 5 s y solo mientras se ve; un fallo no afecta a los modos |
| `LimitesActivity` | Pantalla «Límites» (D32, D36): interruptores, apps restringidas (estado, barra, configuración, hábitos con progreso durante el bloqueo y «Próximo ciclo: …» si hay un cambio pendiente), hábitos, permisos con botones a los ajustes y enlace a «Detalles técnicos». Refresca cada 5 s mientras se ve y solo repinta si cambia algo |
| `EditorRestringidaActivity` | Alta y edición (D33): selector de apps sin protegidas ni las de la otra lista, chips de límite, espera y objetivo con «Otro…» (horas y minutos), «Guardar» y «Quitar de la lista» con confirmación. Errores en rojo debajo; el aviso de D16 como mensaje breve |
| `ControlLimites` | `vista()` para la interfaz; `restringirUi` (rangos D34 y después la validación de siempre), `quitarUi`, `habitoUi` y `ponerFuncionUi` (D35). Todo cambio desde la app queda en el diagnóstico como `CONFIG desde la app: …`; el apagado rechazado, como `FUNCION RECHAZADO desde la app` |
| `Superposicion` | Contenido definitivo (D37): icono, «X está bloqueada», límite usado, cuenta atrás que se refresca cada segundo solo mientras se ve, hora de fin, tarjeta de hábitos con barra y «Abrir» por regla sin cumplir, «Entendido». Sin acceso a uso: explicación y «Conceder acceso». Cuándo se muestra no cambia |
| Notificaciones | Textos definitivos (D38): aviso, bloqueo (con hasta dos «Abrir <hábito>»), regla cumplida y desbloqueo. Al tocarlas se abre «Límites». La notificación fija de los modos no se toca |
| `LimitesUi`, `DetallesLimitesActivity` | Colores, textos, barras, chips y diálogos comunes. La pantalla técnica de la fase 3 pasa a «Detalles técnicos» |

Los modos actuales no se tocan: `MainActivity` solo añade la tarjeta y la arranca y para en `onResume` y `onPause`. Las apps observadas siguen solo por ADB (D39) y no hay PIN (D40).

## Resultados en la tablet

| # | Prueba | Resultado |
|---|---|---|
| U1 | Tarjeta en la pantalla principal | Entre los modos y «Ajustes»; «Sin apps restringidas · toca para añadir» y, después, TikTok con su barra ✅ |
| U2 | Alta desde la app | Calendario como hábito con el selector; TikTok con «Otro…» de 1 min, espera de 4 min y regla de Calendario de 1 min. El diagnóstico registra `CICLO ALTA … limite=60000 espera=240000 reglas={com.huawei.calendar=60000}` ✅ |
| U2 | «Bloqueo real» desde el interruptor | `FUNCION bloqueo=true` y Guardian conectado en unos 90 ms ✅ |
| U2 | Límite alcanzado | Aviso y bloqueo; Guardian fuera en 456 ms (ciclo 1) y 520 ms (ciclo 2). Pantalla nueva con cuenta atrás, hora de fin, Calendario con «Abrir» y «Entendido» ✅ |
| U5 | «Abrir» desde la pantalla de bloqueo | Abre Calendario y lo registra; a los 60 s, `REGLA_CUMPLIDA` y `DESBLOQUEO causa=habitos` (retraso de 3,7 s, el de la cadencia en reposo) ✅ |
| U3 | Rechazos con TikTok bloqueada | Apagar «Bloqueo real»: «Bloqueo activo de TikTok: no se puede apagar» y `FUNCION RECHAZADO desde la app`. Quitar la regla de Calendario: «Bloqueo activo: no se puede quitar la regla de Calendario». Quitar TikTok: «Bloqueo activo: no se puede quitar TikTok de la lista». Nada cambia ✅ |
| U3 | Selector de apps | Se usó para añadir Calendario y TikTok. Que no ofrezca las protegidas ni las de la otra lista no se comprobó app por app en la tablet; aunque alguna apareciera, `ControlLimites` la rechazaría (D27, R-ADI-3) |
| U4 | Cambio a mitad de ciclo | Subir el límite a 15 min con TikTok bloqueada muestra «Próximo ciclo: Límite 15 min · …». El ciclo 2 terminó con 1 min y el ciclo 3 empezó con 15 min (`consumo=13.0s/900.0s`) ✅ |
| U6 | Sin acceso a uso (`appops deny`) | Pantalla de bloqueo con la explicación; «Conceder acceso» abre `UsageAccessSettingsActivity`; el permiso sale en rojo en «Límites» ✅. La tarjeta de la app decía «13 s de 15 min · quedan 15 min» → **corregido** (ver abajo) |
| U7 | Horizontal y texto al 130 % | «Límites» y el editor se leen enteros; los chips caben y nada se corta ✅ |
| U8 | Tocar una notificación | «TikTok vuelve a estar disponible» abre «Límites» ✅. El botón «Abrir <hábito>» de la notificación de bloqueo no se probó: usa el mismo `Intent` que el «Abrir» de la pantalla de bloqueo, que sí funciona |
| U9 | R14 | Ver la regresión ✅ |

**Correcciones durante las pruebas (segunda compilación de la 3.7):**

1. Los cambios hechos desde la app no quedaban en el diagnóstico. Ahora: `CONFIG desde la app: cambio (siguiente ciclo) com.zhiliaoapp.musically limite=900000 espera=240000 reglas={com.huawei.calendar=600000}; aviso: los objetivos suman …` ✅
2. Al apagar y volver a encender un hábito en el editor, el objetivo volvía a 15 min. Ahora recupera el que tenía (comprobado con 10 min) ✅
3. Sin acceso a uso, la tarjeta de la app mostraba el consumo como si nada. Ahora pone «Bloqueada: falta el acceso a datos de uso» en rojo con la barra llena, y la tarjeta de la pantalla principal, «sin acceso a uso» y «1 bloqueada» ✅

## Limitaciones y observaciones

- **`uiautomator dump` desvincula el Guardian** 1–2 s cada vez (registra su propio servicio de accesibilidad): durante las pruebas quitó la pantalla de bloqueo y «Límites» mostró «Sin vincular» un momento. No es un fallo de Modos; en las pruebas del bloqueo hay que usar capturas.
- Si solo cambia el objetivo de un hábito, «Próximo ciclo» repite el mismo resumen («Límite 15 min · espera 4 min · 1 hábito»), porque no muestra los objetivos. Es una mejora menor para más adelante.
- Con «Límites» abierta, el proceso usa unos 31 MB (vistas e iconos) en lugar de 7 MB; al salir, Android los recupera cuando lo necesita.
- La salud de la batería salió como «~0 % · 1 mAh» justo después de un reinicio: es la tarjeta de batería de los modos, que esta fase no toca (el contador de carga del sistema tarda en dar valores).

## Regresión R

| ID | Resultado |
|---|---|
| R1–R4, R7–R9 | `pruebas/resultados/v3.7-fase6.txt` igual a `v3.6-fase5.txt`, salvo la temperatura de la notificación, la rotación inicial (0 esta vez; en la fase 5 era 1 tras el reinicio) y el valor del brillo automático del modo ahorro (11 frente a 60–65, según la luz) ✅ |
| R6, R10 | Sin repetir: `Modes` y el hilo `monitor` no han cambiado |
| R12, R13 | Dos actualizaciones desde Descargas (3.7 y su segunda compilación) con reinicio: servicio, contador, datos, permisos y configuración de límites vuelven solos ✅ |
| R14 | Proceso recién reiniciado (`am crash` + 90 s), pantalla encendida, en reposo, 300 s, con `limites` y `bloqueo` encendidos. «Límites» cerrada: 7,02 MB y 33 ticks; repetición: 6,63 MB y 28 ticks; la fase 5 dio 6,66 MB y 26 ticks en la misma configuración, así que la interfaz no añade coste en reposo (CPU dentro del ruido de 21–40). «Límites» abierta: 31,3 MB y 105 ticks (unos 3,5 ms de CPU por segundo), solo mientras se ve ✅ |
| R5, R11 | Visuales: pendientes del usuario (las capturas de las pruebas están disponibles) |

## Pendiente

- Revisión visual por el usuario de las pantallas nuevas y del botón «Abrir <hábito>» de la notificación de bloqueo.
- Siguen pendientes de fases anteriores: B3b, E5, E8, R5 y R11.
- Estado al terminar: TikTok y Calendario retirados de restringidas y hábitos; `limites` activo, TikTok observado y `bloqueo` apagado (Modos fuera de la accesibilidad; la sonda sigue en ella). Modo ahorro, brillo manual a 34 sin forzar, rotación automática desactivada y `stay_on_while_plugged_in` en 0.
