# Cria a chave de assinatura dos APKs publicados. Rode UMA vez.
# A chave fica FORA do repositório. Faça backup dela e da senha: sem as duas, nenhuma
# atualização futura instala por cima da versão publicada.
param([string]$Keystore = "$env:USERPROFILE\.snupitube\snupitube-release.jks")

$ErrorActionPreference = 'Stop'
# Terminais abertos antes de definir JAVA_HOME não o enxergam: tenta a variável salva e o JDK do IntelliJ.
$javaHome = @($env:JAVA_HOME, [Environment]::GetEnvironmentVariable('JAVA_HOME', 'User')) +
    @(Get-ChildItem 'C:\Program Files\JetBrains\*\jbr' -ErrorAction SilentlyContinue | ForEach-Object FullName) |
    Where-Object { $_ -and (Test-Path (Join-Path $_ 'bin\keytool.exe')) } | Select-Object -First 1
if (-not $javaHome) { throw "keytool não encontrado. Defina JAVA_HOME para um JDK 17+." }
$keytool = Join-Path $javaHome 'bin\keytool.exe'
if (Test-Path $Keystore) { throw "Já existe uma chave em $Keystore. Não sobrescrevo." }

New-Item -ItemType Directory -Force (Split-Path $Keystore) | Out-Null
Write-Host "O keytool vai pedir uma senha (mínimo 6 caracteres) e alguns dados (pode deixar em branco)." -ForegroundColor Cyan
& $keytool -genkeypair -v -keystore $Keystore -alias snupitube -keyalg RSA -keysize 4096 -validity 10000
if ($LASTEXITCODE -eq 0) {
    Write-Host "`nChave criada em $Keystore" -ForegroundColor Green
    Write-Host "FAÇA BACKUP deste arquivo e guarde a senha num gerenciador de senhas." -ForegroundColor Yellow
}
