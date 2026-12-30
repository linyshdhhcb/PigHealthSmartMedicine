# 仅适用于 Windows 的可选硅基流动本机配置，由启动脚本在当前作用域加载。
# 优先使用调用方已指定的服务端点和密钥。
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
