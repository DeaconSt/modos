# Arquitectura de Modos (Android)

Estado: v3.7.1 (fase 7 cerrada). Java 8, sin Gradle ni dependencias; se compila con [build.ps1](../build.ps1) (`aapt2` → `javac` → `d8` → `apksigner`).

## 1. Estructura

```
AndroidManifest.xml          paquete com.gordillo.modos, minSdk 26, targetSdk 29
build.ps1                    pruebas del motor (sin android.jar) + APK firmado con debug.keystore
src/com/gordillo/modos/      app Android
engine/src/...engine/        motor de reglas en Java PURO (sin android.*), entra en el APK
engine/test/...engine/       pruebas del motor (*Pruebas) y Ejecutor sin dependencias
pruebas/regresion.ps1        regresión de los modos en la tablet por ADB
pruebas/resultados/          resultados por versión
poc/ (rama poc/fase0)        app sonda e informe de la fase 0
scripts-pc/                  scripts ADB antiguos (modo juego/normal, restaurar)
docs/                        esta documentación
```

## 2. Componentes actuales

| Componente | Responsabilidad | Hilo |
|---|---|---|
| `Modes` | Aplica un modo (Settings, No molestar, rotación, liberar RAM), guarda `modo`. `aplicar()` es `synchronized` y **no** debe llamarse desde el hilo principal | quien llame |
| `MonitorService` | Servicio en primer plano `START_STICKY`. Hilo de trabajo `monitor` cada 2 s: detecta la app visible (UsageEvents, ventana de 10 s), modo juego automático, cierre diferido de GBox. Hilo principal: superposición, notificación, batería | `monitor` + principal |
| `ModeTile` | Botón del panel; aplica el modo en un hilo aparte | principal + hilo |
| `MainActivity` / `ConfigActivity` / `Ui` | Interfaz (vistas creadas por código). `MainActivity` añade `TarjetaLimites` (D31) debajo de los modos, sin tocar su lógica | principal (+ hilos para aplicar) |
| `BootReceiver` | `BOOT_COMPLETED` y `MY_PACKAGE_REPLACED` → arranca el servicio | principal |
| `Diag` | Registro diario en `/sdcard/Android/data/com.gordillo.modos/files/diag/modos-AAAAMMDD.tsv` (14 días). Nunca lanza | cualquiera |
| `Salud` | Línea `SALUD` del diagnóstico (fase 7, D41): proceso, CPU, PSS, batería, pantalla, interruptores, Guardian y resumen del contador (`ContadorLimites.tomarSalud`). La escribe `MonitorService` al crearse, cada 15 min y al encender o apagar la pantalla. Solo registra; nunca lanza | `monitor` |
| `Funciones` | Interruptores `limites` y `bloqueo` (preferencias `funciones`), apagados por defecto; `bloqueo` solo con `limites` y apagar `limites` apaga `bloqueo` (D24) | cualquiera |
| `Rescate` | Receptor protegido por `WRITE_SECURE_SETTINGS` (solo shell de ADB): `RESCATE`, `FUNCION`, `OBSERVAR`, `RESTRINGIR`, `QUITAR`, `HABITO`, `QUITAR_HABITO`, `REGLA`, `ESTADO` (totales y ciclos); la base se toca fuera del hilo principal (`goAsync`) | principal + hilo |
| `LimitesDb` | `limites.db` (SQLite, WAL). Versión 4: `meta`, `observada`, `sesion_abierta`, `intervalo`, `restringida`, `habito`, `regla`, `ciclo` (con `progreso` y `cumplidas` de los hábitos), `transicion`. Migraciones en `onUpgrade`; `onDowngrade` lanza para no borrar datos | quien llame |
| `ContadorLimites` | Contador y ciclos: `queryEvents(cursor, ahora)` → `ReconstructorSesiones` → `MotorCiclos` → una transacción solo si algo cambia. Estado en memoria (la base se relee solo al arrancar, tras un cambio de configuración o un fallo); cadencia de `engine.Cadencia` (5 s con una app contada delante, 15 s en reposo, nada con la pantalla apagada salvo cerrar la sesión o desbloquear a su hora); la base se cierra tras 60 s sin uso. Latido cada 15 s; pulso del reloj al escribir, al apagar pantalla o tablet y cada 5 min con un ciclo bloqueado; avisos simulados. Solo con `Funciones.LIMITES`; fallos capturados | `limites` |
| `ControlLimites` | Configuración deseada validada (`engine.Configuracion`), estado para `Rescate` y vista para la interfaz (`vista()`); entradas de la interfaz `restringirUi`, `quitarUi`, `habitoUi` (con rangos D34 y registro `CONFIG desde la app`) y `ponerFuncionUi` (D35) | quien llame (fuera del principal) |
| `TarjetaLimites` | Tarjeta de la pantalla principal (D31): lee cada 5 s, solo mientras se ve | principal + hilo |
| `LimitesActivity` | Pantalla «Límites» (D32, D36): interruptores, restringidas con estado y reglas, hábitos y permisos; refresco cada 5 s solo mientras se ve y repintado solo si cambia | principal + hilo |
| `EditorRestringidaActivity` | Alta y edición de una restringida (D33, D34): selector de apps, chips de límite, espera y objetivo con «Otro…» | principal + hilo |
| `LimitesUi` | Colores, textos, barras, chips y diálogos comunes de la interfaz de límites | principal |
| `DetallesLimitesActivity` | La antigua pantalla técnica de solo lectura (fase 3), enlazada como «Detalles técnicos» | principal + hilo |
| `Bloqueo` | Instantánea publicada por el contador (D19) y aviso a los bloqueadores (`Bloqueo.Bloqueador`, interfaz para añadir Device Owner, D1) en el hilo principal | cualquiera → principal |
| `GuardianService` | Servicio de accesibilidad (fase 5): Inicio + superposición `TYPE_ACCESSIBILITY_OVERLAY` al ver una app bloqueada; pantalla dividida, ventana flotante y reintentos (D21–D23); arranca `MonitorService` (D28); se desactiva sin `bloqueo` | principal |
| `ControlBloqueo` | En `MonitorService`: activa, quita y repara la accesibilidad (D24, D25) y hace de respaldo sin Guardian (D26) | principal |
| `Superposicion` | Pantalla de bloqueo compartida por el Guardian y el respaldo (contenido definitivo D37: cuenta atrás, reglas con «Abrir», «Conceder acceso» sin uso) | principal |
| `Reparacion` | Accesibilidad por `Settings.Secure`, acceso a uso (appop) y apps protegidas (D27) | quien llame |
| `engine.Intervalo` | `[inicio, fin)` con `recortar` y `solape` | — |
| `engine.EventoUso`, `Cursor`, `ReconstructorSesiones`, `Lote` | Eventos con tipos propios, cursor con borde y reconstrucción de sesiones por paquete (BUSINESS_RULES §5) | — |
| `engine.MotorCiclos`, `Ciclo`, `ConfigRestringida`, `Transicion`, `Reloj`, `Configuracion`, `Cadencia`, `Instantanea`, `Formato` | Ciclos por app y hábitos (BUSINESS_RULES §2–§4, §6): bloqueo, progreso de los hábitos durante el bloqueo, desbloqueo por espera o por reglas cumplidas, reloj de la espera, validación de cambios (también apps protegidas), consulta en el instante del límite (D20), instantánea para el bloqueo (D19), rangos y apagado desde la interfaz (D34, D35) y formato de duraciones y horas para la interfaz | — |

## 3. Datos

| Almacén | Contenido | Dueño |
|---|---|---|
| `SharedPreferences("modos")` | Modos, ajustes, lista `juegos`, `auto_activo`, `modo_antes_auto`, `gbox_salio`, `rot_prev` | Modos actuales. **No tocar desde lo nuevo** |
| `SharedPreferences("funciones")` | Interruptores de funciones nuevas | `Funciones` |
| `limites.db` | Todo lo del sistema de límites | `LimitesDb` |
| Diagnóstico (almacenamiento externo de la app) | Registro de eventos | `Diag` |

## 4. Arquitectura del sistema de límites

```
            UsageEvents (sistema)                         eventos de ventana (accesibilidad)
                    │                                                  │
                    ▼                                                  ▼
MonitorService ─▶ ContadorLimites ──▶ limites.db         GuardianService (hilo principal)
 hilo "limites"     │  único escritor, transacción          │  Inicio + superposición de accesibilidad
                    ▼                                        │  (pantalla dividida: deshace la división)
               engine/ (Java puro)                           ▲
               ReconstructorSesiones, MotorCiclos,           │ lee sin cerrojo ni base
               Cadencia, Instantanea ── publica ──▶ Bloqueo.actual() ──▶ ControlBloqueo (en MonitorService)
                                                                         reparación de la accesibilidad
                                                                         y respaldo sin Guardian (D26)
```

Principios:
1. **El motor es puro y determinista.** Recibe eventos, configuración y tiempo; devuelve intervalos y transiciones. Todo lo Android (consultas, SQLite, reloj) queda fuera del motor y se le inyecta.
2. **Un único escritor de estado** del sistema de límites (el hilo `limites` del servicio). La interfaz solo lee o propone cambios que el motor valida.
3. **Retroactivo.** El contador reconstruye desde los eventos del sistema; si el proceso estuvo muerto, recupera el tiempo al volver.
4. **Aislado de los modos:** hilo propio, `try/catch` en el perímetro (una excepción no capturada mataría el proceso y con él los modos), interruptor `Funciones.LIMITES`.
5. **Arranque:** el servicio de accesibilidad (que el sistema vincula unos 30 s tras encender, antes que `BOOT_COMPLETED`) arranca el servicio en primer plano; `BootReceiver` queda de respaldo.
6. **Bloqueo (fase 5):** `GLOBAL_ACTION_HOME` + superposición `TYPE_ACCESSIBILITY_OVERLAY` inmediata; sin actividad de bloqueo (Android retrasa actividades 5 s tras pulsar Inicio). El Guardian solo lee la instantánea del contador; nunca escribe estado.

## 5. Particularidades de EMUI 10.1 comprobadas

- `BOOT_COMPLETED` solo llega con *Inicio de aplicaciones → Gestionar manualmente* y los tres interruptores activados.
- Tras actualizar la app, el botón del panel no se reconecta hasta reiniciar la tablet.
- `adb install` falla (`INSTALL_FAILED_ABORTED: User rejected permissions`): instalar desde Descargas.
- Forzar la detención borra la app de la lista de accesibilidad.
- Al reiniciar no quedan `PAUSED` ni `DEVICE_SHUTDOWN` de la app abierta.
- Retención de UsageEvents ≥ 10 días.
- Detalle completo: [INFORME-fase0.md](INFORME-fase0.md) (la app sonda está en la rama `poc/fase0`).
