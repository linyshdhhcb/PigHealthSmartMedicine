#requires -Version 7.2
[CmdletBinding()]
param(
    [Parameter(Mandatory)]
    [ValidatePattern('^muzhi_qa_race_[a-z0-9_]+$')]
    [string]$RaceDatabase
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
$root = Split-Path -Parent $PSScriptRoot
if ($env:DB_URL -cnotmatch '^jdbc:postgresql://(127\.0\.0\.1|localhost):[0-9]+/muzhi_qa_(?!race_)[a-z0-9_]+$') {
    throw 'DB_URL 必须指定本机独立的 muzhi_qa_ 常规测试库，不能使用联测库。'
}
if ($env:MINIO_ENDPOINT -cnotmatch '^http://(127\.0\.0\.1|localhost):[0-9]+/?$') {
    throw 'MINIO_ENDPOINT 必须指向本机隔离的测试服务。'
}
foreach ($name in 'DB_PASSWORD','MINIO_USER','MINIO_PASSWORD','MINIO_BUCKET') {
    if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($name))) {
        throw "请配置测试环境变量 $name。"
    }
}
if (Get-ChildItem Env: | Where-Object Name -Match '^SPRING_(DATASOURCE|FLYWAY|APPLICATION_JSON|CONFIG)') {
    throw '请使用不带 Spring 数据源或配置覆盖的独立终端。'
}

function Invoke-CheckedBuild([string]$Stage, [string]$Program, [string[]]$Arguments) {
    Write-Host "运行 $Stage"
    # MockMvc reports may contain credentials. Never echo native output or persist a combined log.
    $output = & $Program @Arguments 2>&1
    if ($LASTEXITCODE -ne 0) {
        throw "$Stage 失败，退出码 $LASTEXITCODE。请在隔离环境单独排查，勿分享原始日志。"
    }
    if ($Stage -eq '小程序测试') {
        $summary = ($output -join [Environment]::NewLine) -replace '\x1b\[[0-9;]*m',''
        foreach ($metric in 'skipped','todo','cancelled','fail') {
            if ($summary -notmatch "(?m)\b$metric 0\s*$") { throw "小程序测试缺少零值统计 $metric" }
        }
        if ($summary -notmatch '(?m)\bpass ([1-9][0-9]*)\s*$') { throw '未找到小程序测试通过数。' }
        Write-Host "小程序通过 $($Matches[1]) 项"
    }
}

function Confirm-Reports([System.IO.FileInfo[]]$Suites, [string]$OutputRoot = 'target') {
    $total = 0
    foreach ($suite in $Suites) {
        $source = Get-Content -LiteralPath $suite.FullName -Raw
        $package = [regex]::Match($source,'(?m)^package ([\w.]+);').Groups[1].Value
        $class = $package + '.' + $suite.BaseName
        $file = "backend/pighealth-boot/$OutputRoot/surefire-reports/TEST-$class.xml"
        if (!(Test-Path -LiteralPath $file)) { throw "缺少 $class 的测试报告。" }
        [xml]$report = Get-Content -LiteralPath $file -Raw
        $result = $report.testsuite
        $expected = [regex]::Matches($source,'(?m)^\s*@Test\b').Count
        if ($result.name -ne $class -or [int]$result.tests -lt [Math]::Max(1,$expected) -or
            $result.skipped -ne '0' -or $result.errors -ne '0' -or $result.failures -ne '0') {
            throw "$class 存在未执行、跳过或失败用例。"
        }
        $total += [int]$result.tests
    }
    Write-Host "已核对 $($Suites.Count) 份报告，通过 $total 项"
}

$initial = $env:DB_URL
$dbFlag = $env:PIGHEALTH_DB_TEST
$ingestFlag = $env:PIGHEALTH_INGEST_TEST
Push-Location $root
try {
    $env:PIGHEALTH_DB_TEST = 'true'
    $env:PIGHEALTH_INGEST_TEST = 'true'
    $tests = Get-ChildItem backend/pighealth-boot/src/test/java -File -Recurse
    $unit = @($tests | Where-Object Name -Like '*Test.java')
    $integration = @($tests | Where-Object Name -CLike '*IT.java')
    if (!$unit.Count -or !$integration.Count) { throw '未发现完整的后端测试目录。' }
    # Each cached test context owns a connection pool and background workers.
    $contextLimit = '-Dspring.test.context.cache.maxSize=3'
    Invoke-CheckedBuild '后端全量回归' mvn @('-f','backend/pom.xml','-Pqa-verify',$contextLimit,'clean','verify')
    Confirm-Reports $unit 'target/qa-verify'
    & (Join-Path $PSScriptRoot 'check-boot-package.ps1') -OutputRoot 'target/qa-verify'
    $env:DB_URL = $initial -replace '/muzhi_qa_[a-z0-9_]+$',('/' + $RaceDatabase)
    $selected = $integration.BaseName -join ','
    Invoke-CheckedBuild '跨线程集成测试' mvn @('-f','backend/pom.xml','-Pqa-it',$contextLimit,'clean','test',"-Dtest=$selected",'-Dsurefire.failIfNoSpecifiedTests=false')
    Confirm-Reports $integration 'target/qa-it'
    Invoke-CheckedBuild 'Web 生产构建' npm @('--prefix','frontend','run','build')
    if (!(Test-Path frontend/dist/index.html)) { throw '缺少 Web 入口。' }
    Invoke-CheckedBuild '小程序测试' npm @('--prefix','miniapp','test')
    Invoke-CheckedBuild '微信生产构建' npm @('--prefix','miniapp','run','build')
    $dist = 'miniapp/dist/build/mp-weixin'
    $manifest = Get-Content miniapp/src/manifest.json -Raw | ConvertFrom-Json
    $config = Get-Content "$dist/project.config.json" -Raw | ConvertFrom-Json
    if ($manifest.'mp-weixin'.appid -cne 'wx54acde2424a69af2' -or $config.appid -cne $manifest.'mp-weixin'.appid) {
        throw '微信应用编号与项目配置不符。'
    }
    $expected = (Get-Content miniapp/src/pages.json -Raw | ConvertFrom-Json).pages.path
    $pages = (Get-Content "$dist/app.json" -Raw | ConvertFrom-Json).pages
    if (($expected -join ',') -cne ($pages -join ',')) { throw '微信页面与源路由不一致。' }
    foreach ($page in $pages) {
        foreach ($ext in 'wxml','js','json') {
            if (!(Test-Path -LiteralPath "$dist/$page.$ext" -PathType Leaf)) { throw "缺少 $page.$ext" }
        }
    }
    Write-Host "微信构建已核对 $($pages.Count) 页。本地验收通过。"
} finally {
    $env:DB_URL = $initial
    $env:PIGHEALTH_DB_TEST = $dbFlag
    $env:PIGHEALTH_INGEST_TEST = $ingestFlag
    Pop-Location
}
