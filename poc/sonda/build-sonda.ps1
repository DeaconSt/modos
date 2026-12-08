# Compila y firma la app sonda de la fase 0. No instala nada.  Uso: .\poc\sonda\build-sonda.ps1
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$env:JAVA_HOME = "$env:LOCALAPPDATA\Programs\Microsoft\jdk-17.0.10.7-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$bt  = "$env:LOCALAPPDATA\Android\Sdk\build-tools\34.0.0"
$jar = "$env:LOCALAPPDATA\Android\Sdk\platforms\android-29\android.jar"
$ks  = Join-Path $PSScriptRoot '..\..\debug.keystore'
# La clave no esta en git: si falta, se crea (la misma que usa build.ps1 para Modos)
if (-not (Test-Path $ks)) {
  keytool -genkeypair -keystore $ks -storepass android -keypass android -alias modos -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Modos"
}

Remove-Item build -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force build\classes, build\dex | Out-Null
& "$bt\aapt2.exe" compile --dir res -o build\res.zip
if ($LASTEXITCODE) { throw "aapt2 compile fallo" }
& "$bt\aapt2.exe" link -o build\unsigned.apk -I $jar --manifest AndroidManifest.xml build\res.zip --java build\gen
if ($LASTEXITCODE) { throw "aapt2 link fallo" }
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 -cp $jar -d build\classes (Get-ChildItem src, build\gen -Recurse -Filter *.java | ForEach-Object FullName)
if ($LASTEXITCODE) { throw "javac fallo" }
& "$bt\d8.bat" --lib $jar --min-api 29 --output build\dex (Get-ChildItem build\classes -Recurse -Filter *.class | ForEach-Object FullName)
if ($LASTEXITCODE) { throw "d8 fallo" }
Copy-Item build\unsigned.apk build\withdex.apk
Push-Location build\dex; & jar.exe uf ..\withdex.apk classes.dex; Pop-Location
& "$bt\zipalign.exe" -f 4 build\withdex.apk build\aligned.apk
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --out build\Sonda.apk build\aligned.apk
if ($LASTEXITCODE) { throw "apksigner fallo" }
Write-Host "APK listo: poc\sonda\build\Sonda.apk" -ForegroundColor Green
