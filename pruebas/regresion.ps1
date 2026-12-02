# Regresion automatica de los modos actuales (R1-R4, R7, R8 y parte de R9/R12).
# Cambia de modo en la tablet como lo haria el usuario y guarda los ajustes resultantes.
# Uso: .\pruebas\regresion.ps1 -Salida pruebas\resultados\v3.0-base.txt
# Al terminar deja la tablet en el modo en que estaba.
param([Parameter(Mandatory)] [string] $Salida)
$ErrorActionPreference = 'Continue'   # adb escribe avisos en stderr; los errores reales se lanzan con throw
$pk = 'com.gordillo.modos'

function Get-Nodos {
    adb shell uiautomator dump /sdcard/ui.xml | Out-Null
    $x = (adb shell cat /sdcard/ui.xml) -join ''
    foreach ($m in [regex]::Matches($x, '<node [^>]*>')) {
        $n = $m.Value
        $t = if ($n -match ' text="([^"]*)"') { $Matches[1] } else { '' }
        $n -match 'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"' | Out-Null
        [pscustomobject]@{ T = $t; X = ([int]$Matches[1] + [int]$Matches[3]) / 2; Y = ([int]$Matches[2] + [int]$Matches[4]) / 2 }
    }
}

function Wait-Pantalla {
    adb shell input keyevent KEYCODE_WAKEUP
    if ((adb shell "dumpsys window | grep isStatusBarKeyguard") -match 'true') { adb shell input keyevent 82; Start-Sleep 1 }
}

function Open-Modos {
    Wait-Pantalla; adb shell am start -n "$pk/.MainActivity" 2>$null | Out-Null; Start-Sleep 2
    foreach ($i in 1..3) { adb shell input swipe 500 300 500 1100 150 }   # volver arriba
}

function Invoke-Tocar([string] $texto) {
    # La pantalla puede estar en horizontal (el modo juego fija la rotacion): se desplaza hasta encontrarlo
    for ($i = 0; $i -lt 5; $i++) {
        $n = Get-Nodos | Where-Object { $_.T -eq $texto } | Select-Object -First 1
        if ($n) { adb shell input tap $n.X $n.Y; return }
        adb shell input swipe 500 900 500 400 300; Start-Sleep 1
    }
    throw "No encontre '$texto' en pantalla"
}

function Get-ModoActual {
    $chip = Get-Nodos | Where-Object { $_.T -match '^\S+ (JUEGO|AHORRO|NOCHE)$' } | Select-Object -First 1
    if (-not $chip) { return '?' }
    return ($chip.T -replace '^\S+ ', '').ToLower()
}

function Get-Foto([string] $etapa) {
    $o = [ordered]@{ etapa = $etapa }
    foreach ($k in 'window_animation_scale', 'transition_animation_scale', 'animator_duration_scale', 'wifi_scan_always_enabled', 'ble_scan_always_enabled', 'zen_mode') {
        $o["global.$k"] = (adb shell settings get global $k).Trim()
    }
    foreach ($k in 'screen_brightness_mode', 'screen_brightness', 'screen_off_timeout', 'eyes_protection_mode', 'accelerometer_rotation') {
        $o["system.$k"] = (adb shell settings get system $k).Trim()
    }
    $o['superposicion'] = if ((adb shell "dumpsys window windows | grep -E 'Window #.*u0 $pk}'") ) { 'si' } else { 'no' }
    $o['servicio'] = if ((adb shell "dumpsys activity services $pk/.MonitorService | grep ServiceRecord")) { 'vivo' } else { 'PARADO' }
    $o['notificacion'] = ((adb shell "dumpsys notification --noredact | grep 'android.title=String (Modo'" | Select-Object -First 1) -replace '.*android.title=String \((.*)\).*', '$1').Trim()
    return $o
}

if (-not ((adb devices) -match "`tdevice")) { throw 'Tablet no conectada' }
$v = (adb shell dumpsys package $pk | Select-String 'versionName=' | Select-Object -First 1).ToString().Trim()
$res = @("# Regresion de Modos  $(Get-Date -Format 'yyyy-MM-dd HH:mm')  $v")

# El brillo es del usuario: se guarda y se restaura al final para no dejar efectos de la prueba
$brilloModo = (adb shell settings get system screen_brightness_mode).Trim()
$brillo = (adb shell settings get system screen_brightness).Trim()

Open-Modos
$inicial = Get-ModoActual
$res += "modo_inicial=$inicial"
$nombres = @{ 'juego' = 'Modo juego'; 'ahorro' = 'Modo ahorro'; 'noche' = 'Modo noche' }
try {
    $res += (Get-Foto 'inicial').GetEnumerator() | ForEach-Object { "inicial  $($_.Key)=$($_.Value)" }

    foreach ($m in @(@('Modo juego', 'juego'), @('Modo noche', 'noche'), @('Modo ahorro', 'ahorro'), @('Modo juego', 'juego2'), @('Modo ahorro', 'ahorro2'))) {
        Open-Modos
        Invoke-Tocar $m[0]
        Start-Sleep 4
        $res += (Get-Foto $m[1]).GetEnumerator() | ForEach-Object { "$($m[1])  $($_.Key)=$($_.Value)" }
    }

    # R8: boton del panel (alterna juego/ahorro)
    foreach ($e in 'tile1', 'tile2') {
        adb shell cmd statusbar click-tile "$pk/.ModeTile" | Out-Null
        Start-Sleep 4
        $res += (Get-Foto $e).GetEnumerator() | ForEach-Object { "$e  $($_.Key)=$($_.Value)" }
    }
    adb shell cmd statusbar collapse | Out-Null
} catch {
    $res += "ERROR: $_"
    Write-Host "ERROR: $_" -ForegroundColor Red
} finally {
    # Volver siempre al modo y brillo iniciales, aunque la prueba falle a mitad
    if ($nombres.ContainsKey($inicial)) { Open-Modos; Invoke-Tocar $nombres[$inicial]; Start-Sleep 3 }
    adb shell input keyevent KEYCODE_HOME
    adb shell settings put system screen_brightness_mode $brilloModo
    adb shell settings put system screen_brightness $brillo
    $res += "modo_final=$(if ($nombres.ContainsKey($inicial)) { $inicial } else { 'SIN RESTAURAR' })  brillo restaurado=$brilloModo/$brillo"
}

New-Item -ItemType Directory -Force (Split-Path $Salida) | Out-Null
$res | Set-Content -Encoding utf8 $Salida
Write-Host "Resultados en $Salida" -ForegroundColor Green
