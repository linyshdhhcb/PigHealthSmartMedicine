$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'read-dev-env.ps1')
$fixture = New-TemporaryFile
$previous = $env:SERVER_PORT
try {
    $env:SERVER_PORT = '18083'
    $sample = @(
        'DB_PASSWORD=synthetic-db','MINIO_PASSWORD=synthetic-storage','SERVER_PORT=18082',
        'JAVA_TOOL_OPTIONS=ignored','PIGHEALTH_MODEL_FIXTURE_KEY=''a=b''',
        'PIGHEALTH_MODEL_ENDPOINTS=''{"FIXTURE":{"CHAT":"https://example.invalid/chat"}}'''
    )
    Set-Content -LiteralPath $fixture.FullName -Value $sample
    $result = Read-PigHealthEnvironment $fixture.FullName
    if ($result.SERVER_PORT -ne '18083' -or $result.ContainsKey('JAVA_TOOL_OPTIONS') -or
        $result.PIGHEALTH_MODEL_FIXTURE_KEY -ne 'a=b' -or
        ($result.PIGHEALTH_MODEL_ENDPOINTS | ConvertFrom-Json).FIXTURE.CHAT -ne 'https://example.invalid/chat') {
        throw 'Unexpected environment mapping'
    }
    foreach ($invalid in @(@($sample + 'SERVER_PORT=1'), @('DB_PASSWORD=synthetic-db'))) {
        Set-Content -LiteralPath $fixture.FullName -Value $invalid
        try {
            $null = Read-PigHealthEnvironment $fixture.FullName
            throw 'Invalid environment accepted'
        } catch {
            if ($_.Exception.Message -notmatch '^(Duplicate SERVER_PORT|Missing MINIO_PASSWORD) ') { throw }
        }
    }
} finally {
    $env:SERVER_PORT = $previous
    Remove-Item -LiteralPath $fixture.FullName
}
