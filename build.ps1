# Compila, firma, instala y da permisos a la app Modos.
# Uso: .\build.ps1            pruebas del motor + Modos.apk
#      .\build.ps1 -pruebas   solo las pruebas del motor
#      .\build.ps1 -instalar  ademas instala por ADB (en EMUI puede fallar: instalar desde Descargas)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$env:JAVA_HOME = "$env:LOCALAPPDATA\Programs\Microsoft\jdk-17.0.10.7-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$bt  = "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0"
$jar = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-29\android.jar"

Remove-Item build -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force build\classes, build\dex, build\pruebas | Out-Null

# Pruebas del motor en el PC. Se compila SIN android.jar: si el motor usa android.*, falla aqui.
javac --release 8 -Xlint:-options -encoding UTF-8 -d build\pruebas (Get-ChildItem engine -Recurse -Filter *.java | ForEach-Object FullName)
if ($LASTEXITCODE) { throw "javac de las pruebas fallo (el motor no puede usar android.*)" }
$clases = Get-ChildItem engine\test -Recurse -Filter *Pruebas.java | ForEach-Object { ($_.FullName.Substring((Resolve-Path engine\test).Path.Length + 1) -replace '\.java$', '') -replace '\\', '.' }
java -cp build\pruebas com.gordillo.modos.engine.Ejecutor $clases
if ($LASTEXITCODE) { throw "hay pruebas del motor que fallan" }
if ($args -contains '-pruebas') { return }

& "$bt\aapt2.exe" compile --dir res -o build\res.zip
& "$bt\aapt2.exe" link -o build\unsigned.apk -I $jar --manifest AndroidManifest.xml build\res.zip --java build\gen
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -cp $jar -d build\classes (Get-ChildItem src, engine\src, build\gen -Recurse -Filter *.java | ForEach-Object FullName)
if ($LASTEXITCODE) { throw "javac fallo" }
& "$bt\d8.bat" --lib $jar --min-api 26 --output build\dex (Get-ChildItem build\classes -Recurse -Filter *.class | ForEach-Object FullName)
Copy-Item build\unsigned.apk build\withdex.apk
Push-Location build\dex; & jar.exe uf ..\withdex.apk classes.dex; Pop-Location
if (-not (Test-Path debug.keystore)) {
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias modos -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Modos"
}
& "$bt\zipalign.exe" -f 4 build\withdex.apk build\aligned.apk
& "$bt\apksigner.bat" sign --ks debug.keystore --ks-pass pass:android --out Modos.apk build\aligned.apk
Write-Host "APK listo: Modos.apk" -ForegroundColor Green

if ($args -contains '-instalar') {
  adb install -r Modos.apk
  $pk = 'com.gordillo.modos'
  adb shell pm grant $pk android.permission.WRITE_SECURE_SETTINGS
  adb shell appops set $pk WRITE_SETTINGS allow
  adb shell appops set $pk GET_USAGE_STATS allow
  adb shell appops set $pk SYSTEM_ALERT_WINDOW allow
  adb shell cmd notification allow_dnd $pk
  adb shell "dumpsys deviceidle whitelist +$pk"
}
