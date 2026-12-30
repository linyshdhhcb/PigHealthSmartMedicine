function Read-PigHealthEnvironment([string]$Path) {
    $allowed = @(
        'DB_PASSWORD','DB_URL','DB_USER','SERVER_PORT','INDEX_DIRECTORY','REDIS_HOST','REDIS_PORT',
        'MINIO_ENDPOINT','MINIO_USER','MINIO_BUCKET','MINIO_PASSWORD','PIGHEALTH_WEB_ORIGIN',
        'PIGHEALTH_MODEL_ENDPOINTS','PIGHEALTH_MODEL_RATES','PIGHEALTH_REWRITE_ENABLED',
        'PIGHEALTH_MODEL_DEFAULT_REF','PIGHEALTH_MODEL_CHAT_NAME','PIGHEALTH_MODEL_EMBEDDING_NAME',
        'PIGHEALTH_MODEL_RERANK_NAME','PIGHEALTH_MODEL_DIMENSIONS','PIGHEALTH_MODEL_TIMEOUT_SECONDS',
        'PIGHEALTH_WECHAT_APP_ID','PIGHEALTH_WECHAT_SECRET','PIGHEALTH_WECHAT_TODO_TEMPLATE',
        'PIGHEALTH_WECHAT_TODO_FIELD','PIGHEALTH_EMAIL_VERIFICATION_ENABLED','PIGHEALTH_EMAIL_VERIFICATION_SECRET',
        'PIGHEALTH_SMTP_HOST','PIGHEALTH_SMTP_PORT','PIGHEALTH_SMTP_USERNAME','PIGHEALTH_SMTP_PASSWORD',
        'PIGHEALTH_SMTP_FROM','PIGHEALTH_SMTP_STARTTLS','PIGHEALTH_SMTP_SSL'
    )
    $values = @{}
    $seen = @{}
    foreach ($line in Get-Content -LiteralPath $Path -Encoding utf8) {
        if ($line -cnotmatch '^\s*([A-Z][A-Z0-9_]*)\s*=(.*)$') { continue }
        $name = $Matches[1]
        $value = $Matches[2].Trim()
        if ($name -notin $allowed -and $name -cnotmatch '^PIGHEALTH_MODEL_[A-Z][A-Z0-9_]*_KEY$') { continue }
        if ($seen.ContainsKey($name)) { throw "Duplicate $name in deploy/.env" }
        $seen[$name] = $true
        if ($value -match '^"(.*)"$' -or $value -match "^'(.*)'$") { $value = $Matches[1] }
        if (![string]::IsNullOrWhiteSpace($value)) { $values[$name] = $value }
    }
    foreach ($name in @($values.Keys) + @('PIGHEALTH_WECHAT_APP_ID','PIGHEALTH_WECHAT_SECRET')) {
        $current = [Environment]::GetEnvironmentVariable($name)
        if ($name -notin 'DB_PASSWORD','MINIO_PASSWORD' -and ![string]::IsNullOrWhiteSpace($current)) {
            $values[$name] = $current
        }
    }
    foreach ($name in 'DB_PASSWORD','MINIO_PASSWORD') {
        if (!$values[$name]) { throw "Missing $name in deploy/.env" }
    }
    if ([bool]$values.PIGHEALTH_WECHAT_APP_ID -ne [bool]$values.PIGHEALTH_WECHAT_SECRET) {
        throw 'Configure both PIGHEALTH_WECHAT_APP_ID and PIGHEALTH_WECHAT_SECRET or neither.'
    }
    return $values
}
