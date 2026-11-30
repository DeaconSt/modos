# Modos

App Android para la HUAWEI MatePad T (Android 10, sin servicios de Google) que cambia la tablet entre tres modos con un toque.

| Modo | Qué hace |
|---|---|
| 🎮 **Juego** | Sin animaciones, brillo alto, rotación bloqueada, No molestar, libera RAM e indicador flotante de RAM / temperatura / batería |
| 🔋 **Ahorro** | Animaciones 0,5x, brillo automático, pantalla corta y sin escaneos de Wi-Fi/Bluetooth en segundo plano |
| 🌙 **Noche** | Brillo mínimo, filtro de luz azul de Huawei y No molestar |

Extras: botón en el panel de notificaciones, modo juego automático al abrir un juego de tu lista, aviso al llegar al límite de carga y panel de batería con salud estimada.

## Compilar

Requisitos en Windows: JDK 17 y Android SDK (`build-tools;34.0.0`, `platforms;android-29`). No usa Gradle.

```powershell
.\build.ps1             # genera Modos.apk
.\build.ps1 -instalar   # además lo instala por ADB y da los permisos
```

## Permisos que se dan por ADB (una sola vez)

```powershell
adb shell pm grant com.gordillo.modos android.permission.WRITE_SECURE_SETTINGS
adb shell appops set com.gordillo.modos WRITE_SETTINGS allow
adb shell appops set com.gordillo.modos GET_USAGE_STATS allow
adb shell appops set com.gordillo.modos SYSTEM_ALERT_WINDOW allow
adb shell cmd notification allow_dnd com.gordillo.modos
adb shell "dumpsys deviceidle whitelist +com.gordillo.modos"
```

## Firma

`debug.keystore` (contraseña `android`) firma el APK. Hay que conservarlo: Android solo acepta actualizaciones firmadas con la misma clave.

## Scripts de PC

En `scripts-pc/` están los scripts por ADB: modo juego, modo normal y restaurar la configuración original de la tablet.
