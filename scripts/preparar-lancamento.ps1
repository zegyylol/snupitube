# Cria a chave (se ainda não existir) e assina os APKs de release.
$ErrorActionPreference = 'Stop'
$keystore = "$env:USERPROFILE\.snupitube\snupitube-release.jks"
if (-not (Test-Path $keystore)) { & "$PSScriptRoot\criar-chave.ps1" -Keystore $keystore }
if (-not (Test-Path $keystore)) { throw "A chave não foi criada." }
& "$PSScriptRoot\assinar-apks.ps1" -Keystore $keystore
