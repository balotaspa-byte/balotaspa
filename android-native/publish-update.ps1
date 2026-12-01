<#
Publica una versión nueva de BalotasPa para el actualizador automático.

La APK se guarda como archivo del Release v<versionName> de GitHub (Firebase Hosting en plan Spark no admite APK) y
Hosting solo sirve el version.json que consulta la app (la URL del manifiesto está fija dentro de la APK instalada).

Antes: sube versionCode (y versionName) en app\build.gradle.kts y sube el commit de esa versión a GitHub (el tag del
release apunta al último commit de main).
Uso:
  .\publish-update.ps1 -Notes "Qué cambió" -Deploy
  -Optional   no obliga a actualizar (conserva el minVersionCode publicado)
  -SkipBuild  usa la APK ya compilada
  -Deploy     sube la APK al Release de GitHub, publica el version.json en Hosting y verifica ambos
Con -Deploy hace falta sesión de GitHub: `gh auth login`, GH_TOKEN o la credencial que Git ya usa para `git push`.
El repositorio debe seguir siendo público: los teléfonos descargan la APK sin iniciar sesión.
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
$repo = 'balotaspa-byte/balotaspa'
$packageName = 'com.byrios.balotaspa'

function Invoke-Native([scriptblock]$Command) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try { $output = & $Command 2>&1 | Out-String } finally { $ErrorActionPreference = $previous }
    [pscustomobject]@{ Output = $output; ExitCode = $LASTEXITCODE }
}

# Deja lista la sesión de gh para este proceso: sesión existente, GH_TOKEN/GITHUB_TOKEN o la credencial de `git push`.
# El token solo vive en la variable de entorno del proceso; no se imprime ni se guarda.
function Initialize-GitHubAuth {
    if ($env:GH_TOKEN -or $env:GITHUB_TOKEN) { return }
    if ((Invoke-Native { & gh auth status }).ExitCode -eq 0) { return }
    $env:GIT_TERMINAL_PROMPT = '0'
    $env:GCM_INTERACTIVE = 'never'
    $reply = Invoke-Native { "protocol=https`nhost=github.com`nusername=$($repo.Split('/')[0])`n`n" | & git credential fill }
    $line = ($reply.Output -split "`r?`n") | Where-Object { $_ -like 'password=*' } | Select-Object -First 1
    if ($reply.ExitCode -ne 0 -or -not $line) { throw 'No hay sesión de GitHub. Ejecuta "gh auth login" y vuelve a intentarlo.' }
    $env:GH_TOKEN = $line.Substring('password='.Length)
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

$manifestDir = Join-Path $root 'update-site\public\android'
$apkDir = Join-Path $root 'update-site\apk'
New-Item -ItemType Directory -Force -Path $manifestDir, $apkDir | Out-Null
$manifestPath = Join-Path $manifestDir 'version.json'

$minVersionCode = $versionCode
if ($Optional) {
    $previous = $null
    try { $previous = Invoke-RestMethod -Uri "$baseUrl/version.json?ts=$([DateTime]::UtcNow.Ticks)" -UseBasicParsing } catch { }
    if (-not $previous -and (Test-Path $manifestPath)) { $previous = Get-Content $manifestPath -Raw | ConvertFrom-Json }
    $minVersionCode = if ($previous -and $previous.minVersionCode) { [int]$previous.minVersionCode } else { 1 }
    if ($minVersionCode -gt $versionCode) { $minVersionCode = $versionCode }
}

# Firebase Hosting (Spark) cannot host APK binaries. Keep only the manifest there.
Get-ChildItem $manifestDir -Filter '*.apk' | Remove-Item -Force
Get-ChildItem $apkDir -Filter '*.apk' | Remove-Item -Force
$apkName = "BalotasPa-$versionCode.apk"
$tag = "v$versionName"
$apkUrl = "https://github.com/$repo/releases/download/$tag/$apkName"
$published = Join-Path $apkDir $apkName
Copy-Item $apk $published
$file = Get-Item $published
$sha256 = (Get-FileHash $published -Algorithm SHA256).Hash.ToLowerInvariant()

$manifest = [ordered]@{
    versionCode    = $versionCode
    versionName    = $versionName
    apk            = $apkUrl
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
    # Upload and verify the APK before publishing the manifest to users.
    Initialize-GitHubAuth
    $title = "BalotasPa $versionName"
    $release = Invoke-Native { & gh release view $tag --repo $repo }
    if ($release.ExitCode -eq 0) {
        $result = Invoke-Native { & gh release upload $tag $published --repo $repo --clobber }
        if ($result.ExitCode -eq 0) {
            $result = Invoke-Native { & gh release edit $tag --repo $repo --title $title --notes $Notes }
        }
    } else {
        $result = Invoke-Native { & gh release create $tag $published --repo $repo --title $title --notes $Notes --latest }
    }
    if ($result.ExitCode -ne 0) { throw "No se pudo publicar el release $tag en GitHub:`n$($result.Output)" }

    $check = Join-Path ([IO.Path]::GetTempPath()) "balotaspa-check-$versionCode.apk"
    try {
        try { Invoke-WebRequest -Uri $apkUrl -OutFile $check -UseBasicParsing }
        catch { throw "No se pudo descargar $apkUrl (¿el repositorio sigue siendo público?): $($_.Exception.Message)" }
        $remoteSha = (Get-FileHash $check -Algorithm SHA256).Hash.ToLowerInvariant()
        if ($remoteSha -ne $sha256) { throw "La APK del release no coincide (SHA $remoteSha)." }
    } finally { Remove-Item $check -Force -ErrorAction SilentlyContinue }

    # Only then publish the manifest polled by installed apps.
    Push-Location (Join-Path $root 'update-site')
    try {
        & firebase.cmd deploy --only hosting --project $project --non-interactive
        if ($LASTEXITCODE -ne 0) { throw "firebase deploy falló (código $LASTEXITCODE)" }
    } finally { Pop-Location }

    $remote = Invoke-RestMethod -Uri "$baseUrl/version.json?ts=$([DateTime]::UtcNow.Ticks)" -UseBasicParsing
    if ([int]$remote.versionCode -ne $versionCode -or $remote.sha256 -ne $sha256 -or $remote.apk -ne $apkUrl) {
        throw 'El version.json publicado no coincide.'
    }
    Write-Host "Publicado y verificado: $baseUrl/version.json -> $apkUrl"
}
