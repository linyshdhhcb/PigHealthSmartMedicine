# Run after the pighealth-v2 development PostgreSQL container is healthy.
$ErrorActionPreference = 'Stop'
Push-Location (Split-Path -Parent $PSScriptRoot)
try {
    $file = '.codex/postgres.local'
    if (Test-Path -LiteralPath $file) { throw 'Local MCP credentials already exist. No changes made.' }
    git check-ignore -q -- $file
    if ($LASTEXITCODE -ne 0) { throw 'Refusing to write a credential file tracked by Git.' }

    $container = docker ps --filter 'label=com.docker.compose.project=pighealth-v2' --filter 'label=com.docker.compose.service=postgres' --format '{{.ID}}'
    if (@($container).Count -ne 1) { throw 'Start the local pighealth-v2 PostgreSQL service first.' }
    $password = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
    $sql = @"
BEGIN;
CREATE ROLE pighealth_mcp_reader LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOREPLICATION NOBYPASSRLS PASSWORD '$password';
ALTER ROLE pighealth_mcp_reader SET default_transaction_read_only = on;
ALTER ROLE pighealth_mcp_reader SET statement_timeout = '15s';
GRANT CONNECT ON DATABASE pighealth TO pighealth_mcp_reader;
GRANT USAGE ON SCHEMA public TO pighealth_mcp_reader;
GRANT SELECT ON ALL TABLES IN SCHEMA public TO pighealth_mcp_reader;
ALTER DEFAULT PRIVILEGES FOR ROLE pighealth IN SCHEMA public GRANT SELECT ON TABLES TO pighealth_mcp_reader;
COMMIT;
"@
    $sql | docker exec -i $container psql -X -q -v ON_ERROR_STOP=1 -U pighealth -d pighealth 2>$null
    if ($LASTEXITCODE -ne 0) { throw 'Role creation failed. Check database readiness and existing roles. No credentials overwritten.' }
    Set-Content -LiteralPath $file -Encoding ascii -Value "DATABASE_URI=postgresql://pighealth_mcp_reader:$password@postgres:5432/pighealth"
} finally {
    Pop-Location
}
