# StockPilot - one-click start for Windows
#  1. checks / installs Docker Desktop, a JDK (21+) and Maven
#  2. starts MySQL + phpMyAdmin with docker compose
#  3. launches the JavaFX application (mvn javafx:run)
#
# Usage: double-click start-stockpilot.bat   (or: powershell -ExecutionPolicy Bypass -File start-stockpilot.ps1)
# Options: -TestsOnly  -> run the full test suite in Docker instead of starting the app

param([switch]$TestsOnly)

$ErrorActionPreference = 'Stop'
Set-Location -Path $PSScriptRoot

function Step($text) { Write-Host ""; Write-Host "==> $text" -ForegroundColor Cyan }
function Fail($text) { Write-Host ""; Write-Host "ERREUR : $text" -ForegroundColor Red; Read-Host "Appuie sur Entree pour fermer"; exit 1 }
function Has($cmd) { return [bool](Get-Command $cmd -ErrorAction SilentlyContinue) }
function Refresh-Path {
    $env:Path = [Environment]::GetEnvironmentVariable('Path', 'Machine') + ';' + [Environment]::GetEnvironmentVariable('Path', 'User')
}

# ---------------------------------------------------------------- Docker
Step "Verification de Docker"
if (-not (Has 'docker')) {
    Write-Host "Docker Desktop n'est pas installe."
    if (Has 'winget') {
        $answer = Read-Host "L'installer maintenant avec winget ? (o/n)"
        if ($answer -match '^[oOyY]') {
            winget install -e --id Docker.DockerDesktop --accept-package-agreements --accept-source-agreements
            Fail "Docker Desktop vient d'etre installe. Redemarre Windows, ouvre Docker Desktop une fois (accepte les conditions), puis relance ce script."
        }
    }
    Fail "Installe Docker Desktop : https://www.docker.com/products/docker-desktop/ puis relance ce script."
}

cmd /c "docker info >nul 2>&1"
if ($LASTEXITCODE -ne 0) {
    $dockerExe = Join-Path $env:ProgramFiles 'Docker\Docker\Docker Desktop.exe'
    if (Test-Path $dockerExe) {
        Write-Host "Demarrage de Docker Desktop..."
        Start-Process $dockerExe
    }
    $waited = 0
    do {
        Start-Sleep -Seconds 5; $waited += 5
        cmd /c "docker info >nul 2>&1"
    } while ($LASTEXITCODE -ne 0 -and $waited -lt 180)
    if ($LASTEXITCODE -ne 0) { Fail "Docker ne repond pas. Ouvre Docker Desktop, attends qu'il soit 'running', puis relance." }
}
Write-Host "Docker OK"

if (-not (Test-Path '.env')) {
    # Build .env from config/application-local.properties so Docker and the app share the same password
    $props = @{}
    Get-Content 'config\application-local.properties' | Where-Object { $_ -match '^\s*([^#=]+?)\s*=(.*)$' } |
        ForEach-Object { $props[$Matches[1].Trim()] = $Matches[2].Trim() }
    $dbUser = if ($props['stockpilot.db.username']) { $props['stockpilot.db.username'] } else { 'stockpilot_app' }
    $dbPass = $props['stockpilot.db.password']
    if (-not $dbPass) { Fail "stockpilot.db.password est vide dans config\application-local.properties." }
    $rootPass = -join ((48..57) + (65..90) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
    @(
        "MYSQL_ROOT_PASSWORD=$rootPass",
        "STOCKPILOT_DB_NAME=stockpilot",
        "STOCKPILOT_DB_USERNAME=$dbUser",
        "STOCKPILOT_DB_PASSWORD=$dbPass",
        "MYSQL_HOST_PORT=3307",
        "PHPMYADMIN_HOST_PORT=8081"
    ) | Set-Content -Path '.env' -Encoding ASCII
    Write-Host "Fichier .env cree (meme mot de passe que config\application-local.properties)"
}

# ---------------------------------------------------------------- Tests only
if ($TestsOnly) {
    Step "Lancement de tous les tests dans Docker (unitaires + integration MySQL)"
    docker compose up -d --wait mysql
    if ($LASTEXITCODE -ne 0) { Fail "MySQL n'a pas demarre. Voir : docker compose logs mysql" }
    docker compose --profile test run --rm --build tests
    $code = $LASTEXITCODE
    Read-Host "Termine (code $code). Appuie sur Entree pour fermer"
    exit $code
}

# ---------------------------------------------------------------- MySQL
Step "Demarrage de MySQL (port 3307)"
$existingLabels = cmd /c "docker inspect --format={{.Config.Labels}} stockpilot-mysql 2>nul"
if ($LASTEXITCODE -eq 0 -and "$existingLabels" -notmatch 'com\.docker\.compose\.project:stockpilot(\s|\])') {
    # A stockpilot-mysql container already exists (created before this Docker setup): reuse it, keep its data
    Write-Host "Conteneur stockpilot-mysql existant trouve : il est reutilise (tes donnees sont conservees)."
    docker start stockpilot-mysql | Out-Null
    if ($LASTEXITCODE -ne 0) { Fail "Impossible de demarrer le conteneur stockpilot-mysql. Voir : docker logs stockpilot-mysql" }
    $waited = 0
    do {
        Start-Sleep -Seconds 3; $waited += 3
        cmd /c "docker exec stockpilot-mysql mysqladmin ping -h 127.0.0.1 --silent >nul 2>&1"
    } while ($LASTEXITCODE -ne 0 -and $waited -lt 120)
    if ($LASTEXITCODE -ne 0) { Fail "MySQL ne repond pas. Voir : docker logs stockpilot-mysql" }
} else {
    docker compose up -d --wait mysql
    if ($LASTEXITCODE -ne 0) { Fail "Les conteneurs n'ont pas demarre. Voir : docker compose logs mysql" }
}
Write-Host "Base de donnees prete"

# ---------------------------------------------------------------- Java 21+
Step "Verification de Java (21 ou plus)"
function Java-Major {
    if (-not (Has 'java')) { return 0 }
    $out = cmd /c "java -version 2>&1" | Select-Object -First 1
    if ($out -match 'version "(\d+)') { return [int]$Matches[1] }
    return 0
}
function Use-InstalledJdk {
    $jdk = Get-ChildItem -Path "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Java", "$env:USERPROFILE\.jdks" -Directory -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -match '(\d+)' -and [int]$Matches[1] -ge 21 } |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME = $jdk.FullName; $env:Path = "$($jdk.FullName)\bin;$env:Path" }
}
if ((Java-Major) -lt 21) { Use-InstalledJdk }
if ((Java-Major) -lt 21) {
    if (-not (Has 'winget')) { Fail "Installe un JDK 21 ou plus (ex. Temurin 25 : https://adoptium.net) puis relance." }
    Write-Host "Installation du JDK Temurin 25..."
    winget install -e --id EclipseAdoptium.Temurin.25.JDK --accept-package-agreements --accept-source-agreements
    Refresh-Path; Use-InstalledJdk
    if ((Java-Major) -lt 21) { Fail "Le JDK est installe mais pas encore visible. Ferme cette fenetre et relance le script." }
}
if (-not $env:JAVA_HOME) {
    $javaBin = (Get-Command java).Source
    $env:JAVA_HOME = Split-Path (Split-Path $javaBin -Parent) -Parent
}
Write-Host "Java $(Java-Major) OK"

# ---------------------------------------------------------------- Maven
Step "Verification de Maven"
$mvn = 'mvn'
if (-not (Has 'mvn')) {
    $mavenVersion = '3.9.9'
    $mavenHome = Join-Path $PSScriptRoot ".tools\apache-maven-$mavenVersion"
    if (-not (Test-Path "$mavenHome\bin\mvn.cmd")) {
        Write-Host "Telechargement de Maven $mavenVersion (une seule fois)..."
        New-Item -ItemType Directory -Force -Path '.tools' | Out-Null
        $zip = Join-Path $PSScriptRoot '.tools\maven.zip'
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        Invoke-WebRequest -UseBasicParsing -Uri "https://archive.apache.org/dist/maven/maven-3/$mavenVersion/binaries/apache-maven-$mavenVersion-bin.zip" -OutFile $zip
        Expand-Archive -Path $zip -DestinationPath '.tools' -Force
        Remove-Item $zip
    }
    $mvn = "$mavenHome\bin\mvn.cmd"
}
Write-Host "Maven OK"

# ---------------------------------------------------------------- Launch
Step "Lancement de StockPilot"
Write-Host "Au premier lancement, l'application cree les tables et te demande de creer le compte administrateur."
& $mvn -B -q javafx:run
if ($LASTEXITCODE -ne 0) { Fail "L'application s'est arretee avec une erreur (voir ci-dessus)." }
