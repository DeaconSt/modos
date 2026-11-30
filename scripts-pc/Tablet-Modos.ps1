Add-Type -AssemblyName System.Windows.Forms, System.Drawing
$dir = Split-Path -Parent $MyInvocation.MyCommand.Path

$f = New-Object Windows.Forms.Form
$f.Text = 'MatePad - Modos'; $f.Size = '340,230'; $f.StartPosition = 'CenterScreen'
$f.FormBorderStyle = 'FixedDialog'; $f.MaximizeBox = $false

$estado = New-Object Windows.Forms.Label
$estado.Location = '20,150'; $estado.Size = '290,30'; $estado.Text = 'Listo.'

function Run-Modo($script, $texto) {
  $estado.Text = 'Aplicando...'; $f.Refresh()
  $out = & powershell -NoProfile -ExecutionPolicy Bypass -File (Join-Path $dir $script) 2>&1 | Out-String
  if ($LASTEXITCODE -ne 0) { $estado.Text = 'Error: ' + ($out.Trim() -split "`n")[-1] }
  else { $estado.Text = $texto }
}

$b1 = New-Object Windows.Forms.Button
$b1.Text = '🎮  Modo juego'; $b1.Location = '20,20'; $b1.Size = '285,55'
$b1.Font = New-Object Drawing.Font('Segoe UI', 12, [Drawing.FontStyle]::Bold)
$b1.BackColor = '#2E7D32'; $b1.ForeColor = 'White'; $b1.FlatStyle = 'Flat'
$b1.Add_Click({ Run-Modo 'modo-juego.ps1' 'Modo juego activado.' })

$b2 = New-Object Windows.Forms.Button
$b2.Text = '🔋  Modo ahorro'; $b2.Location = '20,85'; $b2.Size = '285,55'
$b2.Font = New-Object Drawing.Font('Segoe UI', 12, [Drawing.FontStyle]::Bold)
$b2.BackColor = '#1565C0'; $b2.ForeColor = 'White'; $b2.FlatStyle = 'Flat'
$b2.Add_Click({ Run-Modo 'modo-normal.ps1' 'Modo ahorro activado.' })

$f.Controls.AddRange(@($b1, $b2, $estado))
[void]$f.ShowDialog()
