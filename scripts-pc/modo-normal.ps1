# Modo normal / ahorro de bateria para HUAWEI MatePad T (por ADB)
# Uso: conecta la tablet por USB y ejecuta:  .\modo-normal.ps1

$ErrorActionPreference = 'Stop'
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) { Write-Host "No se encontro adb." -ForegroundColor Red; exit 1 }
if (-not ((adb devices) -match "`tdevice")) { Write-Host "Tablet no conectada o sin autorizar." -ForegroundColor Red; exit 1 }

Write-Host "Volviendo a modo normal (ahorro de bateria)..." -ForegroundColor Cyan

adb shell settings put global window_animation_scale 0.5
adb shell settings put global transition_animation_scale 0.5
adb shell settings put global animator_duration_scale 0.5
adb shell settings put system screen_brightness_mode 1      # brillo automatico
adb shell settings put system screen_off_timeout 120000     # 2 min
adb shell settings put global wifi_scan_always_enabled 0
adb shell settings put global ble_scan_always_enabled 0

Write-Host "Listo." -ForegroundColor Green
