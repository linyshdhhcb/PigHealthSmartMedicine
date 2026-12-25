#requires -Version 7.2
[CmdletBinding()]
param([switch]$ConfirmLocalDemo)
$ErrorActionPreference = 'Stop'
if (!$ConfirmLocalDemo) { throw 'Use -ConfirmLocalDemo only for a loopback-only development instance.' }
$root = Split-Path -Parent $PSScriptRoot
$sql = Join-Path $root 'deploy/demo-seed.sql'
$hostEndpoint = docker context inspect --format '{{.Endpoints.docker.Host}}'
if ($LASTEXITCODE -or $hostEndpoint -notmatch '^npipe:////\./pipe/') { throw 'Expected local Windows Docker named pipe.' }
$container = 'pighealth-v2-postgres-1'
$identity = docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}/{{index .Config.Labels "com.docker.compose.service"}}' $container
if ($LASTEXITCODE -or $identity -ne 'pighealth-v2/postgres') { throw 'Unexpected database container.' }
$bindings = docker port $container 5432/tcp
if ($LASTEXITCODE -or @($bindings).Count -ne 1 -or $bindings -ne '127.0.0.1:15432') { throw 'Database is not restricted to the expected loopback port.' }
foreach ($p in 18080,5173) {
    if (Get-NetTCPConnection -LocalPort $p -State Listen -ErrorAction SilentlyContinue |
        Where-Object { $_.LocalAddress -notin '127.0.0.1','::1' }) {
        throw "Refusing demo seed: port $p is bound outside loopback."
    }
}
# psql runs via the container's local Unix socket. The SQL independently checks scope.
$previousEncoding = $OutputEncoding
try {
    $OutputEncoding = [Text.UTF8Encoding]::new($false)
    Get-Content -LiteralPath $sql -Encoding utf8 -Raw |
        docker exec -i $container psql -U pighealth -d pighealth -v ON_ERROR_STOP=1 -v MUZHI_LOCAL_DEMO=local-only
    if ($LASTEXITCODE -ne 0) { throw 'Demo seed failed; existing records are unchanged.' }
} finally { $OutputEncoding = $previousEncoding }
Write-Host 'Local demo identities initialized. Existing passwords/roles were not overwritten.'