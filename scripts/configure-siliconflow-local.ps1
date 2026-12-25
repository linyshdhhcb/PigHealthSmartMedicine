#requires -Version 7.2
[CmdletBinding()]
param([switch]$Replace)
$ErrorActionPreference = 'Stop'
if (!$IsWindows) { throw 'This local credential helper uses Windows DPAPI; on other platforms inject environment variables instead.' }
$directory = Join-Path $env:LOCALAPPDATA 'PigHealthSmartMedicine'
$path = Join-Path $directory 'siliconflow-key.dpapi'
if ((Test-Path -LiteralPath $path) -and !$Replace) {
    throw 'A local SiliconFlow credential exists. To rotate it explicitly, use -Replace.'
}
$secret = Read-Host 'SiliconFlow API Key (not echoed)' -AsSecureString
if ($secret.Length -eq 0) { throw 'Empty credential' }
New-Item -ItemType Directory -Path $directory -Force | Out-Null
$secret | ConvertFrom-SecureString | Set-Content -LiteralPath $path -Encoding ascii
Write-Host 'Saved using current Windows user DPAPI. Restart the local backend to load it.'
