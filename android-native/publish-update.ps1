<#
Publica una versión nueva de BalotasPa para el actualizador automático.

Antes: sube versionCode (y versionName) en app\build.gradle.kts.
Uso:
  .\publish-update.ps1 -Notes "Qué cambió" -Deploy
  -Optional   no obliga a actualizar (conserva el minVersionCode publicado)
  -SkipBuild  usa la APK ya compilada
  -Deploy     sube la versión a Firebase Hosting y verifica lo publicado
#>
param(
    [string]$Notes = 'Mejoras y correcciones.',
    [switch]$Optional,
    [switch]$SkipBuild,
    [switch]$Deploy
)

$ErrorActionPreference = 'Stop'
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$root = $PSScriptRoot
$project = 'balotaspa-5061a'
$baseUrl = "https://$project.web.app/android"
$packageName = 'com.byrios.balotaspa'

function Invoke-Native([scriptblock]$Command) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $output = & $Command 2>&1 | Out-String } finally { $ErrorActionPreference = $previous }
    [pscustomobject]@{ Output = $output; ExitCode = $LASTEXITCODE }
}

$gradleText = [IO.File]::ReadAllText((Join-Path $root 'app\build.gradle.kts'))
if ($gradleText -notmatch 'versionCode\s*=\s*(\d+)') { throw 'No se encontró versionCode en app\build.gradle.kts' }
$versionCode = [int]$Matches[1]
if ($gradleText -notmatch 'versionName\s*=\s*"([^"]+)"') { throw 'No se encontró versionName en app\build.gradle.kts' }
$versionName = $Matches[1]
if (-not (Test-Path (Join-Path $root 'keystore.properties'))) {
    throw 'Falta android-native\keystore.properties (copia de C:\Users\georg\BalotasPa-firma). Sin la firma original no se puede actualizar.'
}
Write-Host "Versión $versionName (code $versionCode)"

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.10.7-hotspot' }
if (-not $SkipBuild) {
    Push-Location $root
    try {
        & .\gradlew.bat :app:assembleRelease --no-daemon --max-workers=1 `
            '-Dorg.gradle.jvmargs=-Xmx768m -XX:MaxMetaspaceSize=448m -XX:+UseSerialGC -Dfile.encoding=UTF-8' `
            '-Pkotlin.compiler.execution.strategy=in-process' '-Dorg.gradle.vfs.watch=false' --console=plain
        if ($LASTEXITCODE -ne 0) { throw "Gradle falló (código $LASTEXITCODE)" }
    } finally { Pop-Location }
}

$apk = Join-Path $root 'app\build\outputs\apk\release\app-release.apk'
if (-not (Test-Path $apk)) { throw "No existe $apk (¿se compiló sin firma?)" }

$sdk = $env:ANDROID_HOME
$localProps = Join-Path $root 'local.properties'
if (-not $sdk -and (Test-Path $localProps)) {
    $line = Get-Content $localProps | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if ($line) { $sdk = ($line -replace '^sdk\.dir=', '') -replace '\\\\', '\' -replace '\\:', ':' }
}
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$buildTools = Get-ChildItem (Join-Path $sdk 'build-tools') -Directory |
    Where-Object { Test-Path (Join-Path $_.FullName 'apksigner.bat') } |
    Sort-Object { [version]($_.Name -replace '[^0-9.].*$', '') } -Descending | Select-Object -First 1
if (-not $buildTools) { throw "No se encontró apksigner en $sdk\build-tools" }

$certs = Invoke-Native { & (Join-Path $buildTools.FullName 'apksigner.bat') verify --print-certs $apk }
if ($certs.ExitCode -ne 0) { throw "La firma de la APK no es válida:`n$($certs.Output)" }
if ($certs.Output -match 'CN=Android Debug') { throw 'La APK está firmada con la clave de debug.' }
if ($certs.Output -notmatch 'CN=BalotasPa') { throw "Certificado inesperado:`n$($certs.Output)" }

$badging = Invoke-Native { & (Join-Path $buildTools.FullName 'aapt2.exe') dump badging $apk }
if ($badging.Output -notmatch "package: name='([^']+)' versionCode='(\d+)'") { throw 'No se pudo leer el paquete de la APK.' }
if ($Matches[1] -ne $packageName -or [int]$Matches[2] -ne $versionCode) {
    throw "La APK es $($Matches[1]) code $($Matches[2]); se esperaba $packageName code $versionCode."
}

$outDir = Join-Path $root 'update-site\public\android'
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$manifestPath = Join-Path $outDir 'version.json'

$minVersionCode = $versionCode
if ($Optional) {
    $previous = $null
    try { $previous = Invoke-RestMethod -Uri "$baseUrl/version.json?ts=$([DateTime]::UtcNow.Ticks)" -UseBasicParsing } catch { }
    if (-not $previous -and (Test-Path $manifestPath)) { $previous = Get-Content $manifestPath -Raw | ConvertFrom-Json }
    $minVersionCode = if ($previous -and $previous.minVersionCode) { [int]$previous.minVersionCode } else { 1 }
    if ($minVersionCode -gt $versionCode) { $minVersionCode = $versionCode }
}

Get-ChildItem $outDir -Filter '*.apk' | Remove-Item -Force
$apkName = "BalotasPa-$versionCode.apk"
$published = Join-Path $outDir $apkName
Copy-Item $apk $published
$file = Get-Item $published
$sha256 = (Get-FileHash $published -Algorithm SHA256).Hash.ToLowerInvariant()

$manifest = [ordered]@{
    versionCode    = $versionCode
    versionName    = $versionName
    apk            = $apkName
    sha256         = $sha256
    size           = $file.Length
    minVersionCode = $minVersionCode
    notes          = $Notes
    publishedAt    = [DateTime]::UtcNow.ToString('yyyy-MM-ddTHH:mm:ssZ')
}
[IO.File]::WriteAllText($manifestPath, ($manifest | ConvertTo-Json), (New-Object Text.UTF8Encoding $false))
Write-Host "Listo: $published ($([math]::Round($file.Length / 1MB, 1)) MB)"
Write-Host "SHA-256: $sha256"
Write-Host "Obligatoria: $($minVersionCode -ge $versionCode)"

if ($Deploy) {
    Push-Location (Join-Path $root 'update-site')
    try {
        & firebase.cmd deploy --only hosting --project $project --non-interactive
        if ($LASTEXITCODE -ne 0) { throw "firebase deploy falló (código $LASTEXITCODE)" }
    } finally { Pop-Location }

    $remote = Invoke-RestMethod -Uri "$baseUrl/version.json?ts=$([DateTime]::UtcNow.Ticks)" -UseBasicParsing
    if ([int]$remote.versionCode -ne $versionCode -or $remote.sha256 -ne $sha256) { throw 'El version.json publicado no coincide.' }
    $check = Join-Path ([IO.Path]::GetTempPath()) "balotaspa-check-$versionCode.apk"
    try {
        Invoke-WebRequest -Uri "$baseUrl/$apkName" -OutFile $check -UseBasicParsing
        $remoteSha = (Get-FileHash $check -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($remoteSha -ne $sha256) { throw "La APK publicada no coincide (SHA $remoteSha)." }
    } finally { Remove-Item $check -Force -ErrorAction SilentlyContinue }
    Write-Host "Publicado y verificado: $baseUrl/version.json"
}
