# Modo juego para HUAWEI MatePad T (por ADB)
# Uso: conecta la tablet por USB y ejecuta:  .\modo-juego.ps1
# Para volver:  .\modo-normal.ps1

$ErrorActionPreference = 'Stop'
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { Write-Host "No se encontro adb." -ForegroundColor Red; exit 1 }
if (-not ((adb devices) -match "`tdevice")) { Write-Host "Tablet no conectada o sin autorizar." -ForegroundColor Red; exit 1 }

Write-Host "Activando modo juego..." -ForegroundColor Cyan

# 1. Cerrar apps pesadas en segundo plano
$cerrar = @(
  'com.huawei.phoneservice',          # Huawei Soporte (~280 MB RAM)
  'com.microsoft.office.outlook',
  'com.microsoft.office.officehubrow',
  'com.huawei.appmarket',
  'com.zhiliaoapp.musically',         # TikTok
  'com.samsung.android.oneconnect',
  'jbl.stc.com',
  'org.fdroid.fdroid',
  'com.getmimo',
  'com.android.settings'
)
$cerrar += (adb shell pm list packages | Where-Object { $_ -match 'package:com\.gbox' } | ForEach-Object { ($_ -replace 'package:','').Trim() })
foreach ($p in $cerrar) { adb shell am force-stop $p 2>$null }

# 2. Matar procesos de fondo que se pueden cerrar con seguridad
adb shell am kill-all

# 3. Sin animaciones (respuesta mas rapida)
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

# 4. Brillo fijo alto y pantalla que no se apague a mitad de partida
adb shell settings put system screen_brightness_mode 0
adb shell settings put system screen_brightness 200
adb shell settings put system screen_off_timeout 600000   # 10 min

$mem = adb shell cat /proc/meminfo | Select-String 'MemAvailable'
Write-Host "Listo. $mem" -ForegroundColor Green
Write-Host "Consejo: abre el juego y usa el boton flotante del Asistente de juegos para activar 'Rendimiento' y 'No molestar'."
