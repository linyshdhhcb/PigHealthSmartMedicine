# 在 PowerShell 中运行，先将 JAVA_HOME 指向 JDK 25。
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

    . (Join-Path $PSScriptRoot 'read-dev-env.ps1')
    $settings = Read-PigHealthEnvironment 'deploy/.env'
    $previous = @{}
    foreach ($name in @($settings.Keys) + @('PIGHEALTH_MODEL_ENDPOINTS','PIGHEALTH_MODEL_SILICONFLOW_KEY')) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name)
    }
    try {
        foreach ($name in 'DB_PASSWORD','MINIO_PASSWORD') {
            [Environment]::SetEnvironmentVariable($name, $settings[$name])
        }
        if (Get-Command docker-compose -ErrorAction SilentlyContinue) {
            docker-compose -f deploy/compose.yaml up -d --wait
        } else {
            docker compose -f deploy/compose.yaml up -d --wait
        }
        if ($LASTEXITCODE -ne 0) { throw 'Compose startup failed' }

        if (!$SkipBuild) {
            # 单独存放 javac 编译结果，避免与 IDE 在 target/classes 中的增量编译冲突。
            mvn -f backend/pom.xml -Pqa-verify clean package
            if ($LASTEXITCODE -ne 0) { throw 'Maven build failed' }
        }

        $jar = Get-ChildItem backend/pighealth-boot/target/qa-verify/pighealth-boot-*.jar
        if (@($jar).Count -ne 1) { throw 'Build with scripts/dev.ps1 without -SkipBuild first.' }
        # 使用独立的运行包，方便应用运行期间清理验证构建的输出目录。
        $runtime = Join-Path $PSScriptRoot '../backend/pighealth-boot/target/dev-runtime.jar'
        Copy-Item -LiteralPath $jar.FullName -Destination $runtime -Force
        foreach ($name in $settings.Keys) {
            [Environment]::SetEnvironmentVariable($name, $settings[$name])
        }
        . (Join-Path $PSScriptRoot 'load-siliconflow-local.ps1')
        & (Join-Path $env:JAVA_HOME 'bin/java.exe') -jar $runtime --server.address=127.0.0.1
        if ($LASTEXITCODE -ne 0) { throw 'Application exited with an error' }
    } finally {
        foreach ($name in $previous.Keys) {
            [Environment]::SetEnvironmentVariable($name, $previous[$name])
        }
    }
} finally {
    Pop-Location
}
