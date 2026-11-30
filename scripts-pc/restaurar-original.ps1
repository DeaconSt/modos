# Deshace TODOS los cambios y deja la tablet como estaba el 2026-11-30
# (pantalla sin apagarse, brillo manual 110, animaciones 1x, escaneos activos, GBox sin restriccion)

$ErrorActionPreference = 'Stop'
if (-not ((adb devices) -match "`tdevice")) { Write-Host "Tablet no conectada o sin autorizar." -ForegroundColor Red; exit 1 }

adb shell settings put global window_animation_scale 1.0
adb shell settings put global transition_animation_scale 1.0
adb shell settings delete global animator_duration_scale
adb shell settings put system screen_brightness_mode 0
adb shell settings put system screen_brightness 110
adb shell settings put system screen_off_timeout 2147483647
adb shell settings put global wifi_scan_always_enabled 1
adb shell settings put global ble_scan_always_enabled 1

$gbox = adb shell pm list packages | Where-Object { $_ -match 'package:com\.gbox' } | ForEach-Object { ($_ -replace 'package:','').Trim() }
foreach ($p in $gbox) { adb shell cmd appops set $p RUN_ANY_IN_BACKGROUND allow }
adb shell cmd appops set --uid 10123 RUN_ANY_IN_BACKGROUND allow 2>$null
adb shell "dumpsys deviceidle whitelist +com.gbox.android"   # volver a excluirla de la optimizacion de bateria

Write-Host "Configuracion original restaurada." -ForegroundColor Green
