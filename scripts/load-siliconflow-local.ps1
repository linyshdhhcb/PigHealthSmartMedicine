# Optional local Windows-only SiliconFlow configuration. This file is dot sourced.
# Caller retains authority over an explicit endpoint registry or pre-injected key.
if ([Environment]::OSVersion.Platform -eq [PlatformID]::Win32NT -and !$env:PIGHEALTH_MODEL_ENDPOINTS -and $env:LOCALAPPDATA) {
    $siliconflowCredential = Join-Path $env:LOCALAPPDATA 'PigHealthSmartMedicine/siliconflow-key.dpapi'
    if (Test-Path -LiteralPath $siliconflowCredential) {
        if (!$env:PIGHEALTH_MODEL_SILICONFLOW_KEY) {
            $siliconflowSecure = (Get-Content -LiteralPath $siliconflowCredential -Raw).Trim() | ConvertTo-SecureString
            $env:PIGHEALTH_MODEL_SILICONFLOW_KEY = [System.Net.NetworkCredential]::new('', $siliconflowSecure).Password
            Remove-Variable siliconflowSecure
        }
        $env:PIGHEALTH_MODEL_ENDPOINTS = '{"SILICONFLOW":{"CHAT":"https://api.siliconflow.cn/v1/chat/completions","EMBEDDING":"https://api.siliconflow.cn/v1/embeddings","RERANK":"https://api.siliconflow.cn/v1/rerank","keyRequired":true}}'
    }
    Remove-Variable siliconflowCredential
}
