#requires -Version 7.2
# Compare only classpath migrations and build metadata. Never extract application credentials.
param([ValidateSet('target','target/qa-verify')][string]$OutputRoot = 'target')
$ErrorActionPreference = 'Stop'
$boot = Join-Path $PSScriptRoot '../backend/pighealth-boot'
$jars = @(Get-ChildItem -LiteralPath "$boot/$OutputRoot" -File -Filter 'pighealth-boot-*.jar')
if ($jars.Count -ne 1) { throw '需要且仅需要一个 pighealth-boot 可执行包。' }

$jar = [IO.Compression.ZipFile]::OpenRead($jars[0].FullName)
try {
    $prefix = 'BOOT-INF/classes/db/migration/'
    $sql = @(Get-ChildItem -LiteralPath "$boot/src/main/resources/db/migration" -File -Filter '*.sql')
    $packed = @($jar.Entries | Where-Object { $_.FullName.StartsWith($prefix) -and $_.Name.EndsWith('.sql') })
    if (!$sql.Count -or $packed.Count -ne $sql.Count) { throw 'JAR 内的迁移数量与源码不一致。' }
    foreach ($file in $sql) {
        $entry = $jar.GetEntry($prefix + $file.Name)
        if (!$entry) { throw "JAR 缺少 $($file.Name)" }
        $stream = $entry.Open()
        try {
            $digest = (Get-FileHash -InputStream $stream -Algorithm SHA256).Hash
            if ($digest -ne (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash) {
                throw "JAR 迁移内容与源码不一致 $($file.Name)"
            }
        } finally { $stream.Dispose() }
    }

    $metadata = $jar.GetEntry('BOOT-INF/classes/git.properties')
    if (!$metadata) { throw '构建未记录 Git 版本，请在 Git 工作区执行完整验收。' }
    $reader = [IO.StreamReader]::new($metadata.Open())
    try {
        $properties = ConvertFrom-StringData -StringData $reader.ReadToEnd()
    } finally { $reader.Dispose() }
    $head = git -C $boot rev-parse HEAD
    if ($LASTEXITCODE -or $properties.Count -ne 2 -or $properties['git.commit.id'] -cne $head -or
        $properties['git.dirty'] -cnotin 'true','false') {
        throw '构建提交号、工作区标志或 Git 元数据字段异常。'
    }
    Write-Host "JAR 已逐字节核对 $($sql.Count) 份迁移，提交 $head，构建时含未提交改动 $($properties['git.dirty'])"
} finally {
    $jar.Dispose()
}
