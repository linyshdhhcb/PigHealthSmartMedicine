# Run from PowerShell with JAVA_HOME pointing at JDK 25.
param([switch]$SkipBuild)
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
    # Read only login credentials. Neither evaluate dotenv contents nor forward unrelated settings.
    $wechat = @{}
    $previousWechat = @{}
    foreach ($name in 'PIGHEALTH_WECHAT_APP_ID','PIGHEALTH_WECHAT_SECRET') {
        $previousWechat[$name] = [Environment]::GetEnvironmentVariable($name)
        $wechat[$name] = $previousWechat[$name]
        if (![string]::IsNullOrWhiteSpace($wechat[$name])) { continue }
        $entries = @(Get-Content -LiteralPath deploy/.env | Where-Object { $_ -match "^\s*$name\s*=" })
        if ($entries.Count -gt 1) { throw "Duplicate $name in deploy/.env" }
        if ($entries.Count) {
            $value = ($entries[0] -split '=',2)[1].Trim()
            if ($value -match '^"([^"]*)"$' -or $value -match "^'([^']*)'$") { $value = $Matches[1] }
            $wechat[$name] = $value
        }
    }
    if ([string]::IsNullOrWhiteSpace($wechat.PIGHEALTH_WECHAT_APP_ID) -ne
        [string]::IsNullOrWhiteSpace($wechat.PIGHEALTH_WECHAT_SECRET)) {
        throw 'Configure both PIGHEALTH_WECHAT_APP_ID and PIGHEALTH_WECHAT_SECRET or neither.'
    }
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

        if (!$SkipBuild) {
            # Isolate javac output from IDE incremental compilation in target/classes.
            mvn -f backend/pom.xml -Pqa-verify clean package
            if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }
        }

        $jar = Get-ChildItem backend/pighealth-boot/target/qa-verify/pighealth-boot-*.jar
        if (@($jar).Count -ne 1) { throw 'Build with scripts/dev.ps1 without -SkipBuild first.' }
        # Keep the verifier free to clean its own output while the app is running.
        $runtime = Join-Path $PSScriptRoot '../backend/pighealth-boot/target/dev-runtime.jar'
        Copy-Item -LiteralPath $jar.FullName -Destination $runtime -Force
        foreach ($name in $wechat.Keys) {
            [Environment]::SetEnvironmentVariable($name, $wechat[$name])
        }
        & (Join-Path $env:JAVA_HOME 'bin/java.exe') -jar $runtime --server.address=127.0.0.1
        if ($LASTEXITCODE -ne 0) { throw 'Application exited with an error' }
    } finally {
        foreach ($name in $previousWechat.Keys) {
            [Environment]::SetEnvironmentVariable($name, $previousWechat[$name])
        }
        $env:DB_PASSWORD = $previousPassword
        $env:MINIO_PASSWORD = $previousStorage
        $env:PIGHEALTH_MODEL_ENDPOINTS = $previousEndpoints
        $env:PIGHEALTH_MODEL_SILICONFLOW_KEY = $previousModelKey
    }
} finally {
    Pop-Location
}
