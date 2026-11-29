# Assina os APKs de release (gerados por .\gradlew :android:assembleRelease) e os copia para
# android\build\lancamento com nomes prontos para o GitHub Releases. A senha é pedida aqui e
# só fica na memória deste script.
param([string]$Keystore = "$env:USERPROFILE\.snupitube\snupitube-release.jks")

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
# apksigner.bat precisa de Java; terminais antigos podem não ter JAVA_HOME.
if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = @([Environment]::GetEnvironmentVariable('JAVA_HOME', 'User')) +
        @(Get-ChildItem 'C:\Program Files\JetBrains\*\jbr' -ErrorAction SilentlyContinue | ForEach-Object FullName) |
        Where-Object { $_ } | Select-Object -First 1
}
# SDK: o mesmo que o Gradle usa (local.properties), senão ANDROID_HOME.
$sdkLine = Get-Content "$root\local.properties" -ErrorAction SilentlyContinue | Where-Object { $_ -like 'sdk.dir=*' }
$sdk = if ($sdkLine) { ($sdkLine -replace '^sdk\.dir=', '') -replace '\\(.)', '$1' } else { $env:ANDROID_HOME }
$apksigner = Get-ChildItem "$sdk\build-tools\*\apksigner.bat" | Sort-Object FullName | Select-Object -Last 1
if (-not $apksigner) { throw "apksigner não encontrado em $sdk\build-tools" }
if (-not (Test-Path $Keystore)) { throw "Chave não encontrada: $Keystore (rode scripts\criar-chave.ps1)" }

$version = (Select-String -Path "$root\android\build.gradle.kts" -Pattern 'versionName = "(.+)"').Matches[0].Groups[1].Value
$inputs = Get-ChildItem "$root\android\build\outputs\apk\release\*-release-unsigned.apk"
if (-not $inputs) { throw "Nenhum APK de release. Rode antes: .\gradlew :android:assembleRelease" }

$out = "$root\android\build\lancamento"
New-Item -ItemType Directory -Force $out | Out-Null

$secure = Read-Host "Senha da chave" -AsSecureString
$env:SNUPITUBE_KS_PASS = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure))
try {
    foreach ($apk in $inputs) {
        $abi = $apk.Name -replace '^android-(.+)-release-unsigned\.apk$', '$1'
        $target = "$out\Snupitube-$version-$abi.apk"
        & $apksigner.FullName sign --ks $Keystore --ks-key-alias snupitube --ks-pass env:SNUPITUBE_KS_PASS --out $target $apk.FullName
        if ($LASTEXITCODE -ne 0) { throw "Falhou ao assinar $($apk.Name) (senha errada?)" }
        Write-Host "Assinado: $target" -ForegroundColor Green
    }
} finally {
    Remove-Item Env:SNUPITUBE_KS_PASS -ErrorAction SilentlyContinue
}
Get-ChildItem "$out\*.idsig" -ErrorAction SilentlyContinue | Remove-Item
Write-Host "`nPronto. APKs em $out"
