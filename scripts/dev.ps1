# Run from PowerShell with JAVA_HOME pointing at JDK 25.
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    if (-not $env:JAVA_HOME -or -not (Test-Path (Join-Path $env:JAVA_HOME 'bin/javac.exe'))) {
        throw 'Set JAVA_HOME to a JDK 25 installation.'
    }
    $compiler = & (Join-Path $env:JAVA_HOME 'bin/javac.exe') -version
    if ($compiler -notmatch '^javac 25(\.|$)') { throw "Expected JDK 25, found $compiler" }

    if (-not (Test-Path -LiteralPath deploy/.env)) {
        $db = [guid]::NewGuid().ToString('N')
        $storage = [guid]::NewGuid().ToString('N')
        Set-Content -LiteralPath deploy/.env -Encoding ascii -Value @(
            "DB_PASSWORD=$db", "MINIO_PASSWORD=$storage"
        )
    }

    $password = Get-Content -LiteralPath deploy/.env | Where-Object { $_ -match '^DB_PASSWORD=.' }
    if (@($password).Count -ne 1) { throw 'Expected one DB_PASSWORD in deploy/.env' }
    $previousPassword = $env:DB_PASSWORD
    $previousStorage = $env:MINIO_PASSWORD
    $previousEndpoints = $env:PIGHEALTH_MODEL_ENDPOINTS
    $previousModelKey = $env:PIGHEALTH_MODEL_SILICONFLOW_KEY
    $env:MINIO_PASSWORD = ((Get-Content -LiteralPath deploy/.env | Select-String '^MINIO_PASSWORD=') -split '=', 2)[1]
    $env:DB_PASSWORD = ($password -split '=', 2)[1]
    try {
        . (Join-Path $PSScriptRoot 'load-siliconflow-local.ps1')
        if (Get-Command docker-compose -ErrorAction SilentlyContinue) {
            docker-compose -f deploy/compose.yaml up -d --wait
        } else {
            docker compose -f deploy/compose.yaml up -d --wait
        }
        if ($LASTEXITCODE -ne 0) { throw 'Compose startup failed' }

        mvn -f backend/pom.xml package
        if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }

        $jar = Get-ChildItem backend/pighealth-boot/target/pighealth-boot-*.jar
        if (@($jar).Count -ne 1) { throw 'Run mvn -f backend/pom.xml clean first' }
        & (Join-Path $env:JAVA_HOME 'bin/java.exe') -jar $jar.FullName --server.address=127.0.0.1
        if ($LASTEXITCODE -ne 0) { throw 'Application exited with an error' }
    } finally {
        $env:DB_PASSWORD = $previousPassword
        $env:MINIO_PASSWORD = $previousStorage
        $env:PIGHEALTH_MODEL_ENDPOINTS = $previousEndpoints
        $env:PIGHEALTH_MODEL_SILICONFLOW_KEY = $previousModelKey
    }
} finally {
    Pop-Location
}
