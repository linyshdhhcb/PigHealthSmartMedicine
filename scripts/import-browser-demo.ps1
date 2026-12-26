#requires -Version 7.2
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^muzhi_qa_demo_[a-z0-9_]+$')][string]$Database,
    [switch]$BaselineOnly
)
$ErrorActionPreference = 'Stop'
$pg = 'pighealth-v2-postgres-1'
$storage = 'pighealth-v2-minio-1'
$deploy = Join-Path $PSScriptRoot '../deploy'
$endpoint = docker context inspect --format '{{.Endpoints.docker.Host}}'
if ($env:DOCKER_HOST -or $endpoint -notmatch '^npipe:////\./pipe/' -or $Database -cnotmatch '^muzhi_qa_demo_[a-z0-9_]+$') {
    throw 'Only the local Windows Docker context and an isolated demo database are supported.'
}
foreach ($service in @($pg, $storage)) {
    $ports = @(docker port $service)
    if ($LASTEXITCODE -or !$ports.Count -or ($ports -notmatch ' -> 127\.0\.0\.1:')) {
        throw "Expected loopback-only ports for $service"
    }
}
$source = Join-Path $deploy 'demo-handbook.md'
$digest = 'ef874a29fd899c4927ab8405501de2a096814be7b75de2537cc9565809ed7549'
if ((Get-FileHash $source).Hash -ne $digest) { throw 'Unexpected handbook content.' }
$baseline = docker exec $pg psql -X -U pighealth -d $Database -Atc 'select max(version::int) from flyway_schema_history where success and not exists(select from account) and not exists(select from farm)'
if ($LASTEXITCODE -or $baseline -notin @('92','96','97')) { throw 'Expected an empty V92, V96 or V97 database.' }

# Restore only this original. Never replace an existing object with different bytes.
$restore = @'
set -eu
export MC_HOST_demo="http://$MINIO_ROOT_USER:$MINIO_ROOT_PASSWORD@127.0.0.1:9000"
bucket=demo/muzhi-knowledge
key="$bucket/public/original/244cb37a-ae1d-4306-9865-0c0dd6a6fa77"
mc mb --ignore-existing "$bucket" >/dev/null 2>&1
if ! mc stat "$key" >/dev/null 2>&1; then
    mc ls "$bucket/public/original/" >/dev/null 2>&1
    printf '%s' "$1" | base64 -d | mc pipe "$key" >/dev/null 2>&1
fi
actual=$(mc cat "$key" 2>/dev/null | sha256sum)
test "${actual%% *}" = "$2"
'@
$payload = [Convert]::ToBase64String([IO.File]::ReadAllBytes($source))
docker exec $storage sh -c ($restore.Replace("`r",'')) sh $payload $digest
if ($LASTEXITCODE) { throw 'Could not restore or verify the local handbook.' }

$OutputEncoding = [Text.UTF8Encoding]::new($false)
$files = @('demo-seed.sql', 'demo-browser-v92.sql')
if ($baseline -in @('96','97') -and !$BaselineOnly) { $files += 'demo-browser-v96.sql' }
foreach ($name in $files) {
    Get-Content -Raw -Encoding utf8 (Join-Path $deploy $name) |
        docker exec -i $pg psql -X -q -U pighealth -d $Database -v ON_ERROR_STOP=1 -v MUZHI_LOCAL_DEMO=local-only
    if ($LASTEXITCODE) { throw "Import failed at $name" }
    Write-Host "Imported $name into $Database"
}
