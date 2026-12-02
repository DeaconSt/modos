# Requisitos de Modos (Android)

Fuente: especificación del usuario (2026-12-02) y decisiones de alcance aprobadas. Las reglas detalladas del sistema de límites están en [BUSINESS_RULES.md](BUSINESS_RULES.md).

## 1. Alcance

- **Plataforma:** solo Android nativo (Java, sin Gradle, sin dependencias externas, sin Flutter). Dispositivo: HUAWEI MatePad T10s (AGS3-W09), Android 10 (API 29), EMUI 10.1, arm64, ~4 GB de RAM, sin servicios de Google.
- **iOS:** proyecto posterior e independiente, solo con el control de apps. No se comparte código; se comparte esta especificación y los casos de prueba del motor.
- **No acoplar a ninguna app concreta.** TikTok (`com.zhiliaoapp.musically`) solo se usa como app de prueba. La lista de apps restringidas es genérica.

## 2. Funcionalidades existentes que deben conservarse exactamente

| ID | Funcionalidad | Detalle |
|---|---|---|
| F1 | Modo juego | Animaciones 0; brillo manual (`brillo_juego`, 200 por defecto); apagado de pantalla (`apagado_juego`, 10 min); `eyes_protection_mode=0`; No molestar (si `dnd_juego`); rotación fijada en la orientación actual (si `bloquear_rotacion`) y restaurada al salir (`rot_prev`); libera RAM (`killBackgroundProcesses`) |
| F2 | Modo ahorro | Animaciones 0,5; brillo automático; apagado `apagado_ahorro` (2 min); escaneos Wi-Fi/BLE en segundo plano apagados; protección ocular apagada; No molestar apagado |
| F3 | Modo noche | Animaciones 0,5; brillo manual `brillo_noche` (8); apagado 60 s; `eyes_protection_mode=1` (filtro de luz azul de Huawei); No molestar |
| F4 | Modo juego automático | Si `auto_juego`, al abrir una app de la lista `juegos` pasa a juego y al salir vuelve a `modo_antes_auto`. Desde la 3.1 sobrevive a reinicios del servicio (`auto_activo`) |
| F5 | Superposición | En modo juego (si `overlay`): RAM libre, temperatura y batería, con umbrales de color |
| F6 | Botón del panel (`ModeTile`) | Alterna juego ↔ ahorro |
| F7 | Notificaciones | Fija (modo, batería, temperatura) y aviso de límite de carga (`limite_carga`, `aviso_carga`, atraviesa No molestar) |
| F8 | GBox | Cierre de procesos de fondo de `com.gbox.*` 30 s después de salir (si `cerrar_gbox`); botón "Cerrar GBox ahora"; acceso a "Inicio de aplicaciones" de EMUI |
| F9 | Arranque | Servicio en primer plano al encender (`BootReceiver`) y tras actualizar (`MY_PACKAGE_REPLACED`) |
| F10 | Configuración y permisos | Claves de `SharedPreferences("modos")` sin cambios; paquete `com.gordillo.modos`; firma `debug.keystore`; permisos concedidos por ADB (ver README) |

## 3. Requisitos funcionales nuevos: apps restringidas y hábitos

Resumen (detalle normativo en BUSINESS_RULES.md):

- **R-RES-1** El usuario agrega varias apps a la lista de restringidas; cada una tiene configuración y ciclo independientes.
- **R-RES-2** Cada app restringida tiene un límite de uso acumulado y un tiempo de espera propios (ej.: TikTok 25 min / 4 h; Instagram 40 min / 3 h).
- **R-RES-3** El tiempo solo cuenta con la app en primer plano y se acumula entre sesiones.
- **R-RES-4** Al alcanzar el límite la app queda bloqueada; la espera empieza en el instante del bloqueo.
- **R-RES-5** El consumo y el bloqueo de una app no afectan a otra.
- **R-HAB-1** Catálogo independiente de apps de hábitos.
- **R-HAB-2** Un hábito se asigna a una o varias apps restringidas; cada pareja (restringida, hábito) tiene su propio objetivo.
- **R-HAB-3** El mismo tiempo real de un hábito suma al progreso de todas las reglas que lo usan; cada regla mantiene su progreso y desbloqueo.
- **R-DES-1** Desbloqueo cuando transcurre la espera **o** se completan todos los objetivos de hábitos de esa app.
- **R-DES-2** Los hábitos solo acumulan durante el periodo de bloqueo.
- **R-DES-3** Sin hábitos asignados, solo se desbloquea por espera.
- **R-CIC-1** Al desbloquear: presupuesto restaurado, progreso de hábitos a cero, nuevo ciclo independiente.
- **R-ADI-1** No se pueden reducir ni eliminar objetivos para evadir un bloqueo activo.
- **R-ADI-2** Los cambios de configuración se aplican en el siguiente ciclo.
- **R-ADI-3** Una app no puede ser a la vez restringida y hábito.
- **R-ADI-4** La medición evita pérdidas y duplicaciones ante cierres del proceso, reinicios y cambios de pantalla.

## 4. Requisitos no funcionales

- **Prioridad:** fiabilidad del contador > persistencia > bloqueo > interfaz.
- **Aislamiento:** nada de lo nuevo puede alterar los modos actuales (código en paquete propio, datos en `limites.db`, interruptores `Funciones` apagados por defecto, motor en su propio hilo con fallos aislados).
- **Exactitud del contador:** error ≤ 5 s + 1 % por escenario; **nunca** contar más que el tiempo real.
- **Persistencia:** sobrevive a matar el proceso, reiniciar y cambiar la hora; escritura transaccional.
- **Coste:** en reposo, < 5 % de diferencia de batería/RAM respecto a la versión anterior.
- **Rescate:** siempre debe poder apagarse por ADB (`Rescate`).
- **Requisito de instalación (EMUI):** Modos en *Inicio de aplicaciones → Gestionar manualmente* con los tres interruptores activados.
- **Sin dependencias:** solo SDK de Android 29 y JDK 17; el motor (`engine/`) compila sin `android.jar`.
