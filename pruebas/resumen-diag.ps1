<#
.SYNOPSIS
  Resume el diagnostico de Modos y el registro de la sonda de un periodo (fase 7, D43). Solo lee archivos del PC.

.DESCRIPTION
  Antes: adb pull /sdcard/Android/data/com.gordillo.modos/files/diag        <Modos>
         adb pull /sdcard/Android/data/com.gordillo.modos.sonda/files/diag  <Sonda>
  Genera un informe en Markdown con:
    - contador frente a la sonda (sesiones perdidas, duplicadas, de mas o con error > 5 s + 1 %),
    - retraso de las transiciones (CICLO),
    - latencias del bloqueo por via, respaldo y fugas (la sonda ve una app bloqueada delante),
    - desconexiones del Guardian y reparaciones,
    - proceso: arranques, reinicios del servicio, muertes deducidas y errores,
    - coste a partir de las lineas SALUD (3.7.1): CPU, PSS, bateria por hora y antiguedad del cursor.
  La reconstruccion de sesiones de la sonda se hace aqui, sin el motor, para que la comparacion sea independiente.

.EXAMPLE
  .\pruebas\resumen-diag.ps1 -Modos diag\modos -Sonda diag\sonda -Desde '2026-12-04 10:00' -Hasta '2026-12-07 10:00' -Salida pruebas\resultados\fase7-resumen.md
#>
param(
    [Parameter(Mandatory = $true)][string]$Modos,
    [string]$Sonda = '',
    [string]$Desde = '',
    [string]$Hasta = '',
    [string]$Salida = '',
    # Paquetes contados ademas de los que salen del registro (observadas por ADB, por ejemplo)
    [string[]]$Paquetes = @()
)

$ErrorActionPreference = 'Stop'
$cultura = [Globalization.CultureInfo]::InvariantCulture

function ConvertTo-Wall([string]$texto) {
    if ($texto -eq '') { return $null }
    $d = [datetime]::Parse($texto, $cultura)
    return [long]([DateTimeOffset]::new($d).ToUnixTimeMilliseconds())
}
$wDesde = ConvertTo-Wall $Desde
$wHasta = ConvertTo-Wall $Hasta

function Test-EnPeriodo([long]$w) {
    if ($null -ne $wDesde -and $w -lt $wDesde) { return $false }
    if ($null -ne $wHasta -and $w -ge $wHasta) { return $false }
    return $true
}

function Get-Campo([string]$msg, [string]$clave) {
    $m = [regex]::Match($msg, "(?:^|\s)$([regex]::Escape($clave))=(\S+)")
    if ($m.Success) { return $m.Groups[1].Value }
    return $null
}

function Format-Hora([long]$w) {
    return [DateTimeOffset]::FromUnixTimeMilliseconds($w).ToLocalTime().ToString('dd/MM HH:mm:ss', $cultura)
}

function Format-Seg([double]$ms) { return ('{0:0.0} s' -f ($ms / 1000.0)).Replace(',', '.') }

function Get-Percentil([double[]]$v, [double]$p) {
    if ($v.Count -eq 0) { return $null }
    $o = $v | Sort-Object
    $i = [math]::Ceiling($p * $o.Count) - 1
    if ($i -lt 0) { $i = 0 }
    return $o[$i]
}

function Read-Lineas([string]$dir, [string]$patron, [int]$colFuente) {
    $res = New-Object System.Collections.Generic.List[object]
    if ($dir -eq '' -or -not (Test-Path $dir)) { return $res }
    foreach ($f in (Get-ChildItem -Path $dir -Filter $patron | Sort-Object Name)) {
        foreach ($l in [IO.File]::ReadLines($f.FullName, [Text.Encoding]::UTF8)) {
            $c = $l.Split("`t")
            if ($c.Count -le $colFuente) { continue }
            $w = 0L
            if (-not [long]::TryParse($c[1], [ref]$w)) { continue }
            $res.Add([pscustomobject]@{
                wall = $w; elapsed = [long]$c[2]; boot = $c[$colFuente - 1]; fuente = $c[$colFuente]
                msg = ($c[($colFuente + 1)..($c.Count - 1)] -join "`t"); cols = $c })
        }
    }
    return $res
}

# ---------------------------------------------------------------- lectura
$todasModos = Read-Lineas $Modos 'modos-*.tsv' 4
$lm = @($todasModos | Where-Object { Test-EnPeriodo $_.wall })
$todasSonda = Read-Lineas $Sonda 'sonda-*.tsv' 5
$ls = @($todasSonda | Where-Object { Test-EnPeriodo $_.wall })

$out = New-Object System.Collections.Generic.List[string]
function Add-Linea([string]$t) { $out.Add($t) }

$ini = if ($lm.Count) { Format-Hora $lm[0].wall } else { '-' }
$fin = if ($lm.Count) { Format-Hora $lm[-1].wall } else { '-' }
Add-Linea "# Resumen del diagnostico de Modos"
Add-Linea ""
Add-Linea "Periodo: $ini - $fin. Lineas: Modos $($lm.Count), sonda $($ls.Count)."
$horas = 0.0
if ($lm.Count -gt 1) { $horas = ($lm[-1].wall - $lm[0].wall) / 3600000.0 }
Add-Linea ("Duracion: {0:0.0} h. Arranques de la tablet (boot_count distintos): {1}." -f $horas, (@($lm | Select-Object -ExpandProperty boot -Unique)).Count).Replace(',', '.')
Add-Linea ""
$porFuente = $lm | Group-Object fuente | Sort-Object Count -Descending | ForEach-Object { "$($_.Name) $($_.Count)" }
Add-Linea ("Lineas por fuente: " + ($porFuente -join ', ') + '.')

# ---------------------------------------------------------------- configuracion y estados (desde todo el registro)
$restringidas = @{}   # paquete -> lista de reglas (habitos)
$habitosDe = @{}      # habito -> conjunto de restringidas
$bloqueos = New-Object System.Collections.Generic.List[object]   # paquete, ciclo, desde, hasta
$abiertos = @{}
$altas = New-Object System.Collections.Generic.List[object]       # paquete, desde, hasta (de ALTA a BAJA)
$transiciones = New-Object System.Collections.Generic.List[object]
foreach ($l in $todasModos) {
    if ($l.fuente -ne 'CICLO') { continue }
    $m = [regex]::Match($l.msg, '^(\S+)#(\d+) (\w+) @(\d+)')
    if (-not $m.Success) { continue }
    $p = $m.Groups[1].Value; $ciclo = $m.Groups[2].Value; $tipo = $m.Groups[3].Value; $ts = [long]$m.Groups[4].Value
    if ($tipo -eq 'BAJA') { foreach ($x in $altas) { if ($x.paquete -eq $p -and $x.hasta -eq [long]::MaxValue) { $x.hasta = $ts } } }
    if ($tipo -eq 'ALTA') {
        $restringidas[$p] = $true
        $altas.Add([pscustomobject]@{ paquete = $p; desde = $ts; hasta = [long]::MaxValue })
        $r = [regex]::Match($l.msg, 'reglas=\{([^}]*)\}')
        if ($r.Success -and $r.Groups[1].Value -ne '') {
            foreach ($par in $r.Groups[1].Value.Split(',')) {
                $h = $par.Split('=')[0].Trim()
                if (-not $habitosDe.ContainsKey($h)) { $habitosDe[$h] = @{} }
                $habitosDe[$h][$p] = $true
            }
        }
    }
    if ($tipo -eq 'BLOQUEO') { $abiertos["$p#$ciclo"] = [pscustomobject]@{ paquete = $p; ciclo = $ciclo; desde = $ts; hasta = [long]::MaxValue } ; $bloqueos.Add($abiertos["$p#$ciclo"]) }
    if ($tipo -eq 'DESBLOQUEO' -and $abiertos.ContainsKey("$p#$ciclo")) { $abiertos["$p#$ciclo"].hasta = $ts }
    if (Test-EnPeriodo $l.wall) {
        $ret = Get-Campo $l.msg 'retraso'
        $retMs = $null
        if ($ret) { $retMs = [double]::Parse($ret.TrimEnd('s'), $cultura) * 1000 }
        $transiciones.Add([pscustomobject]@{ paquete = $p; ciclo = $ciclo; tipo = $tipo; ts = $ts; retraso = $retMs; wall = $l.wall })
    }
}
$contados = @{}
foreach ($p in $restringidas.Keys) { $contados[$p] = $true }
foreach ($p in $habitosDe.Keys) { $contados[$p] = $true }
foreach ($p in $Paquetes) { $contados[$p] = $true }
foreach ($l in $lm) { if ($l.fuente -eq 'SESION') { $contados[$l.msg.Split(' ')[0]] = $true } }

# Alta de la restringida p que se solapa con [a, z), o $null si en ese tramo no estaba en la lista
function Get-Alta([string]$p, [long]$a, [long]$z) {
    foreach ($x in $altas) { if ($x.paquete -eq $p -and $a -lt $x.hasta -and $z -gt $x.desde) { return $x } }
    return $null
}

function Test-Bloqueada([string]$p, [long]$t) {
    foreach ($b in $bloqueos) { if ($b.paquete -eq $p -and $t -ge $b.desde -and $t -lt $b.hasta) { return $true } }
    return $false
}

Add-Linea ""
Add-Linea "Restringidas: $((@($restringidas.Keys) | Sort-Object) -join ', '). Habitos: $((@($habitosDe.Keys) | Sort-Object) -join ', '). Contadas: $((@($contados.Keys) | Sort-Object) -join ', ')."

# ---------------------------------------------------------------- sesiones de la sonda (reconstruccion propia)
$sesSonda = New-Object System.Collections.Generic.List[object]
if ($todasSonda.Count) {
    $vistos = @{}
    $eventos = New-Object System.Collections.Generic.List[object]
    foreach ($l in $todasSonda) {
        if ($l.fuente -ne 'EV') { continue }
        $c = $l.cols
        $ts = [long](($c[9]) -replace '^ts=', '')
        $clave = "$ts|$($c[6])|$($c[7])|$($c[8])"
        if ($vistos.ContainsKey($clave)) { continue }
        $vistos[$clave] = $true
        $eventos.Add([pscustomobject]@{ ts = $ts; tipo = $c[6]; paquete = $c[7]; clase = $c[8] })
    }
    $eventos = $eventos | Sort-Object ts
    $act = @{}      # paquete -> conjunto de clases en RESUMED
    $inicio = @{}   # paquete -> inicio de la sesion
    $vacio = @{}    # paquete -> instante en que se quedo sin actividades (hueco < 1 s)
    function Close-Sesion($p, $finTs, $cierre) {
        $sesSonda.Add([pscustomobject]@{ paquete = $p; inicio = $inicio[$p]; fin = $finTs; cierre = $cierre })
        $inicio.Remove($p); $act.Remove($p); $vacio.Remove($p)
    }
    foreach ($e in $eventos) {
        foreach ($p in @($vacio.Keys)) { if ($e.ts - $vacio[$p] -ge 1000) { Close-Sesion $p $vacio[$p] 'PAUSA' } }
        switch ($e.tipo) {
            'ACTIVITY_RESUMED' {
                $p = $e.paquete
                if (-not $act.ContainsKey($p)) { $act[$p] = @{} }
                if (-not $inicio.ContainsKey($p)) { $inicio[$p] = $e.ts }
                $act[$p][$e.clase] = $true
                $vacio.Remove($p)
            }
            { $_ -in 'ACTIVITY_PAUSED', 'ACTIVITY_STOPPED' } {
                $p = $e.paquete
                if ($act.ContainsKey($p)) {
                    $act[$p].Remove($e.clase)
                    if ($act[$p].Count -eq 0) { $vacio[$p] = $e.ts }
                }
            }
            { $_ -in 'SCREEN_NON_INTERACTIVE', 'DEVICE_SHUTDOWN' } {
                foreach ($p in @($inicio.Keys)) { $f = $e.ts; if ($vacio.ContainsKey($p)) { $f = $vacio[$p] }; Close-Sesion $p $f 'PANTALLA' }
            }
            'DEVICE_STARTUP' {
                # EMUI no deja PAUSED al reiniciar: el arranque solo es una cota superior del final
                foreach ($p in @($inicio.Keys)) { $f = $e.ts; if ($vacio.ContainsKey($p)) { $f = $vacio[$p] }; Close-Sesion $p $f 'REINICIO' }
            }
        }
    }
    foreach ($p in @($inicio.Keys)) { if ($vacio.ContainsKey($p)) { Close-Sesion $p $vacio[$p] 'PAUSA' } else { Close-Sesion $p ([long]::MaxValue) 'ABIERTA' } }
}
$sesSondaPeriodo = @($sesSonda | Where-Object { $contados.ContainsKey($_.paquete) -and (Test-EnPeriodo $_.inicio) })

# ---------------------------------------------------------------- contador frente a la sonda
$sesModos = @($lm | Where-Object { $_.fuente -eq 'SESION' } | ForEach-Object {
    [pscustomobject]@{ paquete = $_.msg.Split(' ')[0]; inicio = [long](Get-Campo $_.msg 'inicio'); fin = [long](Get-Campo $_.msg 'fin'); cierre = (Get-Campo $_.msg 'cierre') } })

Add-Linea ""
Add-Linea "## Contador frente a la sonda"
Add-Linea ""
if (-not $todasSonda.Count) { Add-Linea "Sin registro de la sonda: no se compara." }
else {
    $usadas = @{}
    $filas = New-Object System.Collections.Generic.List[string]
    $nOk = 0; $nMal = 0; $nDeMas = 0; $nSinRef = 0; $nLatido = 0
    foreach ($s in ($sesModos | Sort-Object inicio)) {
        $durM = $s.fin - $s.inicio
        $cands = @($sesSonda | Where-Object { $_.paquete -eq $s.paquete -and $_.inicio -lt ($s.fin + 1000) -and $_.fin -gt ($s.inicio - 1000) })
        if (-not $cands.Count) { $nSinRef++; $filas.Add("| $(Format-Hora $s.inicio) | $($s.paquete) | $(Format-Seg $durM) | - | - | $($s.cierre) | sin referencia |"); continue }
        $ref = $cands | Sort-Object { [math]::Abs($_.inicio - $s.inicio) } | Select-Object -First 1
        $usadas["$($ref.paquete)|$($ref.inicio)"] = $true
        $finRef = $ref.fin
        if ($finRef -eq [long]::MaxValue) { $finRef = $s.fin }
        # Una restringida cuenta desde su alta (D5): la sesion de la sonda se recorta igual
        $iniRef = $ref.inicio
        $alta = Get-Alta $s.paquete $s.inicio $s.fin
        if ($null -ne $alta -and $alta.desde -gt $iniRef) { $iniRef = $alta.desde }
        $durS = $finRef - $iniRef
        $dif = $durM - $durS
        $tol = 5000 + 0.01 * $durS
        $estado = 'ok'
        if ($s.cierre -eq 'LATIDO' -or $ref.cierre -eq 'REINICIO') {
            $nLatido++
            # La sonda solo da una cota superior (el arranque, que incluye el apagado): se comprueba que Modos no
            # cuente mas; la perdida (<= 15 s por D17) se revisa a mano con el diario y el ultimo VIVO
            if ($dif -gt 1000) { $estado = 'DE MAS'; $nDeMas++ }
            else { $estado = 'reinicio: no cuenta de mas (perdida a revisar a mano)'; $nOk++ }
        }
        elseif ($dif -gt 1000) { $estado = 'DE MAS'; $nDeMas++ }
        elseif ([math]::Abs($dif) -gt $tol) { $estado = 'ERROR > 5 s + 1 %'; $nMal++ }
        else { $nOk++ }
        if ($estado -ne 'ok') { $filas.Add("| $(Format-Hora $s.inicio) | $($s.paquete) | $(Format-Seg $durM) | $(Format-Seg $durS) | $(Format-Seg $dif) | $($s.cierre)/$($ref.cierre) | $estado |") }
    }
    # Duplicadas: dos SESION del mismo paquete que se solapan
    $nDup = 0
    foreach ($g in ($sesModos | Group-Object paquete)) {
        $o = @($g.Group | Sort-Object inicio)
        for ($i = 1; $i -lt $o.Count; $i++) {
            if ($o[$i].inicio -lt $o[$i - 1].fin) { $nDup++; $filas.Add("| $(Format-Hora $o[$i].inicio) | $($g.Name) | $(Format-Seg ($o[$i].fin - $o[$i].inicio)) | - | - | - | DUPLICADA (se solapa) |") }
        }
    }
    # Perdidas: sesiones de la sonda de paquetes contados sin SESION en Modos. Un habito solo cuenta con su
    # restringida bloqueada; una sesion que sigue abierta al final del periodo no se cuenta
    $nPerdidas = 0
    foreach ($r in $sesSondaPeriodo) {
        if ($usadas.ContainsKey("$($r.paquete)|$($r.inicio)") -or $r.cierre -eq 'ABIERTA') { continue }
        if ($r.fin - $r.inicio -lt 1000) { continue }
        $esperada = ($null -ne (Get-Alta $r.paquete $r.inicio $r.fin)) -or ($Paquetes -contains $r.paquete)
        if (-not $esperada -and $habitosDe.ContainsKey($r.paquete)) {
            foreach ($rp in $habitosDe[$r.paquete].Keys) { if ((Test-Bloqueada $rp $r.inicio) -or (Test-Bloqueada $rp $r.fin)) { $esperada = $true } }
        }
        if (-not $esperada) { continue }
        $hay = $sesModos | Where-Object { $_.paquete -eq $r.paquete -and $_.inicio -lt $r.fin -and $_.fin -gt $r.inicio }
        if ($hay) { continue }
        $nPerdidas++
        $filas.Add("| $(Format-Hora $r.inicio) | $($r.paquete) | - | $(Format-Seg ($r.fin - $r.inicio)) | - | -/$($r.cierre) | PERDIDA |")
    }
    $totM = ($sesModos | ForEach-Object { $_.fin - $_.inicio } | Measure-Object -Sum).Sum
    Add-Linea "Sesiones de Modos: $($sesModos.Count) ($(Format-Seg $totM)). Correctas: $nOk. Error > 5 s + 1 %: $nMal. **De mas: $nDeMas.** Duplicadas: $nDup. Perdidas: $nPerdidas. Sin referencia en la sonda: $nSinRef. Cerradas por latido o reinicio: $nLatido."
    if ($filas.Count) {
        Add-Linea ""
        Add-Linea "| Inicio | Paquete | Modos | Sonda | Diferencia | Cierre M/S | Estado |"
        Add-Linea "|---|---|---:|---:|---:|---|---|"
        foreach ($f in $filas) { Add-Linea $f }
    }
}

# ---------------------------------------------------------------- transiciones
Add-Linea ""
Add-Linea "## Transiciones (CICLO)"
Add-Linea ""
if (-not $transiciones.Count) { Add-Linea "Ninguna." }
else {
    Add-Linea "| Tipo | N | Retraso mediano | p95 | Maximo |"
    Add-Linea "|---|---:|---:|---:|---:|"
    foreach ($g in ($transiciones | Group-Object tipo | Sort-Object Name)) {
        $v = [double[]]@($g.Group | Where-Object { $null -ne $_.retraso } | ForEach-Object { $_.retraso })
        if ($v.Count) { Add-Linea "| $($g.Name) | $($g.Count) | $(Format-Seg (Get-Percentil $v 0.5)) | $(Format-Seg (Get-Percentil $v 0.95)) | $(Format-Seg (($v | Measure-Object -Maximum).Maximum)) |" }
        else { Add-Linea "| $($g.Name) | $($g.Count) | - | - | - |" }
    }
    # D20: con la app delante el bloqueo debe detectarse en <= 1 s
    $lentos = @($transiciones | Where-Object { $_.tipo -eq 'BLOQUEO' -and $_.retraso -gt 1000 } | ForEach-Object {
        $t = $_
        $delante = @($sesSonda | Where-Object { $_.paquete -eq $t.paquete -and $_.inicio -le $t.ts -and $_.fin -ge $t.ts }).Count -gt 0
        if ($delante) { $t } })
    Add-Linea ""
    Add-Linea "Bloqueos con la app delante detectados en mas de 1 s (D20): $($lentos.Count)."
    foreach ($t in $lentos) { Add-Linea "- $(Format-Hora $t.ts) $($t.paquete)#$($t.ciclo): $(Format-Seg $t.retraso)" }
    $otros = @($transiciones | Where-Object { $_.tipo -in 'AVISO', 'DESBLOQUEO', 'REGLA_CUMPLIDA' -and $_.retraso -gt 15000 })
    Add-Linea "Avisos, desbloqueos y reglas con mas de 15 s de retraso: $($otros.Count) (con la pantalla apagada se detectan al encenderla o a su hora)."
    foreach ($t in $otros) { Add-Linea "- $(Format-Hora $t.ts) $($t.paquete)#$($t.ciclo) $($t.tipo): $(Format-Seg $t.retraso)" }
}

# ---------------------------------------------------------------- bloqueo
Add-Linea ""
Add-Linea "## Bloqueo"
Add-Linea ""
$bl = @($lm | Where-Object { $_.fuente -eq 'BLOQUEO' -and $_.msg -match ' via=' })
if ($bl.Count) {
    Add-Linea "| Via | N | lat_ms mediana | p95 | Maximo |"
    Add-Linea "|---|---:|---:|---:|---:|"
    foreach ($g in ($bl | Group-Object { Get-Campo $_.msg 'via' } | Sort-Object Name)) {
        $v = [double[]]@($g.Group | ForEach-Object { Get-Campo $_.msg 'lat_ms' } | Where-Object { $_ } | ForEach-Object { [double]$_ })
        if ($v.Count) { Add-Linea "| $($g.Name) | $($g.Count) | $(Get-Percentil $v 0.5) | $(Get-Percentil $v 0.95) | $(($v | Measure-Object -Maximum).Maximum) |" }
        else { Add-Linea "| $($g.Name) | $($g.Count) | - | - | - |" }
    }
}
else { Add-Linea "Ningun bloqueo aplicado en el periodo." }
$reint = @($lm | Where-Object { $_.fuente -eq 'BLOQUEO' -and $_.msg -match 'sigue visible' }).Count
$abrir = @($lm | Where-Object { $_.fuente -eq 'BLOQUEO' -and $_.msg -match '^abrir desde' }).Count
Add-Linea ""
Add-Linea "Reintentos (app aun visible): $reint. 'Abrir <habito>' desde la pantalla de bloqueo: $abrir."

# Fugas: la sonda ve una app bloqueada en primer plano con el bloqueo real encendido. El estado del interruptor
# sale de las lineas que lo dicen (FUNCION, SERVICIO onCreate, SALUD) y de RESCATE
$tramosBloqueo = New-Object System.Collections.Generic.List[object]
$on = $null
foreach ($l in $todasModos) {
    $v = $null
    if ($l.fuente -in 'FUNCION', 'SERVICIO', 'SALUD' -and $l.msg -notmatch 'RECHAZADO') { $v = Get-Campo $l.msg 'bloqueo' }
    if ($l.fuente -eq 'RESCATE' -and $l.msg -match 'apagados') { $v = 'false' }
    if ($null -eq $v) { continue }
    if ($v -eq 'true' -and $null -eq $on) { $on = $l.wall }
    if ($v -eq 'false' -and $null -ne $on) { $tramosBloqueo.Add(@($on, $l.wall)); $on = $null }
}
if ($null -ne $on) { $tramosBloqueo.Add(@($on, [long]::MaxValue)) }
function Get-SolapeBloqueo([long]$a, [long]$z) {
    $t = 0L
    foreach ($r in $tramosBloqueo) { $x = [math]::Max($a, $r[0]); $y = [math]::Min($z, $r[1]); if ($y -gt $x) { $t += $y - $x } }
    return $t
}
$fugas = New-Object System.Collections.Generic.List[string]
foreach ($b in $bloqueos) {
    foreach ($s in ($sesSonda | Where-Object { $_.paquete -eq $b.paquete -and $_.inicio -lt $b.hasta -and $_.fin -gt $b.desde })) {
        $a = [math]::Max($s.inicio, $b.desde); $z = [math]::Min($s.fin, $b.hasta)
        if ($z -eq [long]::MaxValue) { continue }
        if (-not (Test-EnPeriodo $a)) { continue }
        $d = Get-SolapeBloqueo $a $z
        if ($d -gt 1000) { $fugas.Add("- $(Format-Hora $a) $($b.paquete)#$($b.ciclo): $(Format-Seg $d) delante estando bloqueada (sesion de la sonda cerrada por $($s.cierre))") }
    }
}
Add-Linea "Tramos con el bloqueo real encendido: $($tramosBloqueo.Count). Fugas de mas de 1 s (la sonda ve la app bloqueada delante con el bloqueo encendido): $($fugas.Count)."
foreach ($f in $fugas) { Add-Linea $f }

# ---------------------------------------------------------------- guardian
Add-Linea ""
Add-Linea "## Guardian y reparaciones"
Add-Linea ""
$episodios = New-Object System.Collections.Generic.List[object]
$caida = $null
foreach ($l in $lm) {
    if ($l.fuente -ne 'GUARDIAN') { continue }
    if ($l.msg -match '^onUnbind' -and $null -eq $caida) { $caida = $l }
    elseif ($l.msg -match '^se desactiva') { $caida = $null }
    elseif ($l.msg -match '^conectado' -and $null -ne $caida) {
        $episodios.Add([pscustomobject]@{ desde = $caida.wall; ms = $l.wall - $caida.wall; mismoBoot = ($l.boot -eq $caida.boot) })
        $caida = $null
    }
}
$largos = @($episodios | Where-Object { $_.mismoBoot -and $_.ms -gt 2500 })
Add-Linea "Conexiones: $(@($lm | Where-Object { $_.fuente -eq 'GUARDIAN' -and $_.msg -match '^conectado' }).Count). Desconexiones con vuelta: $($episodios.Count) (en el mismo arranque: $(@($episodios | Where-Object mismoBoot).Count); de mas de 2,5 s: $($largos.Count))."
foreach ($e in $largos) { Add-Linea "- $(Format-Hora $e.desde): $(Format-Seg $e.ms) sin Guardian" }
if ($null -ne $caida) { Add-Linea "- Sin Guardian desde $(Format-Hora $caida.wall) hasta el final del periodo." }
$rep = $lm | Where-Object { $_.fuente -eq 'REPARACION' } | Group-Object { ($_.msg -replace '\(.*', '').Trim() }
foreach ($g in $rep) { Add-Linea "- REPARACION '$($g.Name)': $($g.Count)" }

# ---------------------------------------------------------------- proceso
Add-Linea ""
Add-Linea "## Proceso"
Add-Linea ""
$cuenta = { param($f, $re) @($lm | Where-Object { $_.fuente -eq $f -and $_.msg -match $re }).Count }
Add-Linea "SERVICIO onCreate: $(& $cuenta 'SERVICIO' '^onCreate'); START_STICKY: $(& $cuenta 'SERVICIO' 'START_STICKY'); onDestroy: $(& $cuenta 'SERVICIO' '^onDestroy'); ARRANQUE: $(& $cuenta 'ARRANQUE' '.'); contador iniciado: $(& $cuenta 'LIMITES' 'contador iniciado')."
# Muertes: onCreate en el mismo arranque sin onDestroy antes
# (las lineas de los 3 s anteriores al onCreate ya son del proceso nuevo; si hay MY_PACKAGE_REPLACED cerca, es una
# actualizacion). Con SALUD (3.7.1) la linea 'inicio' da el pid y el tiempo de vida del proceso nuevo
$muertes = New-Object System.Collections.Generic.List[string]
$destruido = $true
for ($i = 0; $i -lt $lm.Count; $i++) {
    $l = $lm[$i]
    if ($l.fuente -eq 'SERVICIO' -and $l.msg -match '^onDestroy') { $destruido = $true }
    if ($l.fuente -eq 'SERVICIO' -and $l.msg -match '^onCreate') {
        $j = $i - 1
        while ($j -ge 0 -and ($lm[$j].wall -gt $l.wall - 3000 -or $lm[$j].fuente -eq 'ARRANQUE')) { $j-- }
        if (-not $destruido -and $j -ge 0 -and $lm[$j].boot -eq $l.boot) {
            $act = @($lm | Where-Object { $_.fuente -eq 'ARRANQUE' -and $_.msg -match 'PACKAGE_REPLACED' -and [math]::Abs($_.wall - $l.wall) -lt 60000 }).Count -gt 0
            $tipo = 'muerte'; if ($act) { $tipo = 'actualizacion' }
            $muertes.Add("- $(Format-Hora $l.wall) ($tipo): ultima linea del proceso anterior $(Format-Hora $lm[$j].wall), $(Format-Seg ($l.wall - $lm[$j].wall)) antes: $($lm[$j].fuente) $($lm[$j].msg.Substring(0, [math]::Min(60, $lm[$j].msg.Length)))")
        }
        $destruido = $false
    }
}
Add-Linea "Vueltas del servicio sin onDestroy en el mismo arranque (muerte del proceso o actualizacion): $($muertes.Count)."
foreach ($m in $muertes) { Add-Linea $m }
$errores = $lm | Where-Object { $_.msg -match '^ERROR ' } | Group-Object { "$($_.fuente) " + ($_.msg -replace ':.*', '') }
Add-Linea ""
Add-Linea "Errores: $(@($lm | Where-Object { $_.msg -match '^ERROR ' }).Count)."
foreach ($g in $errores) { Add-Linea "- $($g.Name) ($($g.Count)); primero $(Format-Hora $g.Group[0].wall): $($g.Group[0].msg)" }
$rech = @($lm | Where-Object { $_.msg -match 'RECHAZADO' }).Count
Add-Linea "Cambios rechazados (CONFIG/FUNCION): $rech. Modos aplicados (MODO): $(@($lm | Where-Object fuente -eq 'MODO').Count); automatico (AUTO): $(@($lm | Where-Object fuente -eq 'AUTO').Count)."

# ---------------------------------------------------------------- salud y coste
Add-Linea ""
Add-Linea "## Salud y coste (lineas SALUD, 3.7.1)"
Add-Linea ""
$salud = @($lm | Where-Object { $_.fuente -eq 'SALUD' -and $_.msg -match ' pid=' } | ForEach-Object {
    $m = $_.msg
    [pscustomobject]@{
        wall = $_.wall; elapsed = $_.elapsed; boot = $_.boot; porque = $m.Split(' ')[0]
        pid = Get-Campo $m 'pid'; cpu = [double](Get-Campo $m 'cpu_ms'); pss = [double](Get-Campo $m 'pss_kb')
        bat = [int](Get-Campo $m 'bat'); carga = (Get-Campo $m 'carga') -eq 'true'; pantalla = (Get-Campo $m 'pantalla') -eq 'true'
        pasos = Get-Campo $m 'pasos'; fallos = Get-Campo $m 'fallos'; maxms = Get-Campo $m 'max_ms'
        cursor = Get-Campo $m 'cursor_s'; rot = Get-Campo $m 'rotacion'; guardian = Get-Campo $m 'guardian'; bloqueo = Get-Campo $m 'bloqueo'
    } })
if (-not $salud.Count) { Add-Linea "Sin lineas SALUD (version anterior a la 3.7.1)." }
else {
    Add-Linea "Lineas SALUD: $($salud.Count); procesos distintos: $(@($salud | Select-Object -ExpandProperty pid -Unique).Count)."
    # CPU por proceso
    Add-Linea ""
    Add-Linea "| Proceso | Desde | Horas | CPU (s) | % de un nucleo | PSS min-max (MB) |"
    Add-Linea "|---|---|---:|---:|---:|---|"
    foreach ($g in ($salud | Group-Object { "$($_.boot)/$($_.pid)" })) {
        $o = @($g.Group | Sort-Object elapsed)
        $h = ($o[-1].elapsed - $o[0].elapsed) / 3600000.0
        $cpu = ($o[-1].cpu - $o[0].cpu) / 1000.0
        $pct = '-'
        if ($h -gt 0) { $pct = ('{0:0.000}' -f (100.0 * $cpu / ($h * 3600))).Replace(',', '.') }
        $p = @($o | Where-Object { $_.pss -gt 0 } | ForEach-Object { $_.pss / 1024.0 })
        $pr = '-'
        if ($p.Count) { $pr = ('{0:0.0}-{1:0.0}' -f ($p | Measure-Object -Minimum).Minimum, ($p | Measure-Object -Maximum).Maximum).Replace(',', '.') }
        Add-Linea ("| $($g.Name) | $(Format-Hora $o[0].wall) | {0:0.0} | {1:0.0} | $pct | $pr |" -f $h, $cpu).Replace(',', '.')
    }
    # Bateria sin cargar, por estado de la pantalla en cada tramo
    $tramos = @{ 'encendida' = @(0.0, 0.0); 'apagada' = @(0.0, 0.0) }
    $o = @($salud | Sort-Object wall)
    for ($i = 1; $i -lt $o.Count; $i++) {
        $a = $o[$i - 1]; $b = $o[$i]
        if ($a.boot -ne $b.boot -or $a.carga -or $b.carga -or $a.bat -lt 0 -or $b.bat -lt 0) { continue }
        $k = 'apagada'; if ($a.pantalla) { $k = 'encendida' }
        $tramos[$k][0] += ($b.wall - $a.wall) / 3600000.0
        $tramos[$k][1] += ($a.bat - $b.bat)
    }
    Add-Linea ""
    foreach ($k in 'encendida', 'apagada') {
        $hh = $tramos[$k][0]; $dd = $tramos[$k][1]
        $tasa = '-'
        if ($hh -gt 0) { $tasa = ('{0:0.00} %/h' -f ($dd / $hh)).Replace(',', '.') }
        Add-Linea ("Bateria sin cargar, pantalla ${k}: " + ("{0:0.0}" -f $hh).Replace(",", ".") + " h, $dd puntos, $tasa.")
    }
    # Contador
    $peri = @($salud | Where-Object { $_.porque -eq 'periodo' -and $_.pantalla -and $_.cursor -and [long]$_.cursor -ge 0 })
    $cmax = 0; if ($peri.Count) { $cmax = ($peri | ForEach-Object { [long]$_.cursor } | Measure-Object -Maximum).Maximum }
    $viejos = @($peri | Where-Object { [long]$_.cursor -gt 30 })
    $fal = ($salud | Where-Object { $_.fallos } | ForEach-Object { [long]$_.fallos } | Measure-Object -Sum).Sum
    $mx = ($salud | Where-Object { $_.maxms } | ForEach-Object { [long]$_.maxms } | Measure-Object -Maximum).Maximum
    Add-Linea ""
    Add-Linea "Contador: fallos de paso $fal; paso mas lento $mx ms; cursor con la pantalla encendida: maximo $cmax s, $($viejos.Count) lineas con mas de 30 s (el cursor solo avanza si hay eventos nuevos: revisar cada caso con la sonda)."
    $sinG = @($salud | Where-Object { $_.bloqueo -eq 'true' -and $_.guardian -eq 'false' })
    Add-Linea "Lineas con bloqueo encendido y Guardian sin conectar: $($sinG.Count)."
    foreach ($s in $sinG) { Add-Linea "- $(Format-Hora $s.wall) ($($s.porque))" }
    # Rotacion: cambios del valor
    $prev = $null; $cambios = New-Object System.Collections.Generic.List[string]
    foreach ($s in $o) { if ($null -ne $prev -and $s.rot -ne $prev.rot) { $cambios.Add("$(Format-Hora $s.wall) $($prev.rot)->$($s.rot) ($($s.porque), arranque $($s.boot))") }; $prev = $s }
    Add-Linea "Cambios de la rotacion automatica entre lineas SALUD: $($cambios.Count)."
    foreach ($c in $cambios) { Add-Linea "- $c" }
    # Huecos: mas de 20 min entre lineas del mismo proceso con la tablet despierta
    $huecos = New-Object System.Collections.Generic.List[string]
    foreach ($g in ($salud | Group-Object { "$($_.boot)/$($_.pid)" })) {
        $q = @($g.Group | Sort-Object elapsed)
        for ($i = 1; $i -lt $q.Count; $i++) {
            if ($q[$i].elapsed - $q[$i - 1].elapsed -gt 20 * 60000 -and $q[$i - 1].pantalla) {
                $huecos.Add("- $(Format-Hora $q[$i - 1].wall) -> $(Format-Hora $q[$i].wall) con la pantalla encendida al empezar")
            }
        }
    }
    Add-Linea "Huecos de mas de 20 min entre lineas SALUD empezando con la pantalla encendida: $($huecos.Count)."
    foreach ($h in $huecos) { Add-Linea $h }
}

# ---------------------------------------------------------------- sonda
if ($ls.Count) {
    Add-Linea ""
    Add-Linea "## Sonda"
    Add-Linea ""
    $vivo = @($ls | Where-Object { $_.fuente -eq 'VIVO' } | Sort-Object wall)
    $hv = 0
    for ($i = 1; $i -lt $vivo.Count; $i++) { if ($vivo[$i].boot -eq $vivo[$i - 1].boot -and $vivo[$i].elapsed - $vivo[$i - 1].elapsed -gt 20 * 60000) { $hv++ } }
    $tard = @($ls | Where-Object { $_.fuente -eq 'EV' -and $_.msg -match 'tardio=1' }).Count
    Add-Linea "VIVO: $($vivo.Count); huecos de mas de 20 min en un mismo arranque: $hv. Eventos marcados como tardios: $tard. Sesiones reconstruidas de paquetes contados: $($sesSondaPeriodo.Count)."
}

# ---------------------------------------------------------------- salida
if ($Salida -ne '') {
    $dir = Split-Path -Parent $Salida
    if ($dir -and -not (Test-Path $dir)) { New-Item -ItemType Directory -Force $dir | Out-Null }
    [IO.File]::WriteAllLines((Join-Path (Resolve-Path -LiteralPath (& { if ($dir) { $dir } else { '.' } })) (Split-Path -Leaf $Salida)), $out, (New-Object Text.UTF8Encoding($false)))
    Write-Host "Resumen escrito en $Salida"
}
else { $out | ForEach-Object { Write-Output $_ } }
