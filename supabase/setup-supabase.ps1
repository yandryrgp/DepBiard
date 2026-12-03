param(
    [string]$PublicUrl = ""
)

$ErrorActionPreference = "Stop"

# =====================================================================
# DeptBoard - Instalador automatico de Supabase Autohospedado (Windows)
# Requisitos: Docker Desktop (activo) y Git para Windows.
# Uso en PowerShell:
#   powershell -ExecutionPolicy Bypass -File .\supabase\setup-supabase.ps1
# Con IP o dominio especifico:
#   powershell -ExecutionPolicy Bypass -File .\supabase\setup-supabase.ps1 -PublicUrl "http://192.168.1.50:8000"
# =====================================================================

$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$DeployDir = Join-Path $ScriptDir "docker-stack"
$SchemaFile = Join-Path $ScriptDir "schema.sql"

foreach ($cmd in @("git", "docker")) {
    if (-not (Get-Command $cmd -ErrorAction SilentlyContinue)) {
        throw "Falta el programa requerido '$cmd'. Instalalo antes de continuar."
    }
}

docker compose version | Out-Null
if ($LASTEXITCODE -ne 0) {
    throw "'docker compose' no esta disponible. Asegurate de abrir Docker Desktop."
}

if (-not (Test-Path $SchemaFile)) {
    throw "No se encontro $SchemaFile"
}

if ([string]::IsNullOrWhiteSpace($PublicUrl)) {
    $DetectedIp = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
        Where-Object {
            $_.IPAddress -notlike "127.*" -and
            $_.IPAddress -notlike "169.254.*" -and
            $_.InterfaceAlias -notmatch "vEthernet|Docker|Loopback"
        } |
        Select-Object -First 1 -ExpandProperty IPAddress
    if ([string]::IsNullOrWhiteSpace($DetectedIp)) {
        $DetectedIp = "127.0.0.1"
    }
    $PublicUrl = "http://$($DetectedIp):8000"
}
$PublicUrl = $PublicUrl.TrimEnd("/")

function New-RandomHex([int]$ByteLength) {
    $bytes = New-Object byte[] $ByteLength
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    return ([System.BitConverter]::ToString($bytes) -replace "-", "").ToLowerInvariant()
}

function ConvertTo-Base64Url([byte[]]$Bytes) {
    $b64 = [Convert]::ToBase64String($Bytes)
    return $b64.TrimEnd("=").Replace("+", "-").Replace("/", "_")
}

function New-SupabaseJwt([string]$Role, [string]$Secret) {
    $iat = [DateTimeOffset]::UtcNow.ToUnixTimeSeconds()
    $exp = $iat + 315360000
    $headerJson = '{"alg":"HS256","typ":"JWT"}'
    $payloadJson = "{`"role`":`"$Role`",`"iss`":`"supabase`",`"iat`":$iat,`"exp`":$exp}"

    $utf8 = [System.Text.UTF8Encoding]::new($false)
    $headerB64 = ConvertTo-Base64Url ($utf8.GetBytes($headerJson))
    $payloadB64 = ConvertTo-Base64Url ($utf8.GetBytes($payloadJson))
    $unsigned = "$headerB64.$payloadB64"

    $hmac = [System.Security.Cryptography.HMACSHA256]::new($utf8.GetBytes($Secret))
    try {
        $sigBytes = $hmac.ComputeHash($utf8.GetBytes($unsigned))
    } finally {
        $hmac.Dispose()
    }
    $sigB64 = ConvertTo-Base64Url $sigBytes
    return "$unsigned.$sigB64"
}

Write-Host "[1/5] Descargando configuracion oficial Docker de Supabase en $DeployDir ..."
if (-not (Test-Path (Join-Path $DeployDir ".git"))) {
    git clone --depth 1 --filter=blob:none --sparse https://github.com/supabase/supabase $DeployDir
    if ($LASTEXITCODE -ne 0) { throw "Error clonando repositorio supabase." }
    git -C $DeployDir sparse-checkout set docker
    if ($LASTEXITCODE -ne 0) { throw "Error configurando sparse-checkout." }
}

$DockerDir = Join-Path $DeployDir "docker"
Push-Location $DockerDir
try {
    if (-not (Test-Path ".env")) {
        Copy-Item ".env.example" ".env"
    }

    $PostgresPassword = New-RandomHex 20
    $JwtSecret = New-RandomHex 32
    $DashboardPassword = New-RandomHex 12
    $SecretKeyBase = New-RandomHex 32
    $VaultEncKey = New-RandomHex 16
    $AnonKey = New-SupabaseJwt -Role "anon" -Secret $JwtSecret
    $ServiceRoleKey = New-SupabaseJwt -Role "service_role" -Secret $JwtSecret

    $EnvLines = [System.Collections.Generic.List[string]](Get-Content ".env")
    function Set-EnvVar([string]$Key, [string]$Value) {
        $prefix = "$Key="
        $updated = $false
        for ($i = 0; $i -lt $EnvLines.Count; $i++) {
            if ($EnvLines[$i].StartsWith($prefix)) {
                $EnvLines[$i] = "$Key=$Value"
                $updated = $true
                break
            }
        }
        if (-not $updated) {
            $EnvLines.Add("$Key=$Value")
        }
    }

    Write-Host "[2/5] Configurando credenciales y autoconsentimiento GoTrue en .env ..."
    Set-EnvVar "POSTGRES_PASSWORD" $PostgresPassword
    Set-EnvVar "JWT_SECRET" $JwtSecret
    Set-EnvVar "ANON_KEY" $AnonKey
    Set-EnvVar "SERVICE_ROLE_KEY" $ServiceRoleKey
    Set-EnvVar "DASHBOARD_USERNAME" "deptboard_admin"
    Set-EnvVar "DASHBOARD_PASSWORD" $DashboardPassword
    Set-EnvVar "SECRET_KEY_BASE" $SecretKeyBase
    Set-EnvVar "VAULT_ENC_KEY" $VaultEncKey
    Set-EnvVar "API_EXTERNAL_URL" $PublicUrl
    Set-EnvVar "SUPABASE_PUBLIC_URL" $PublicUrl
    Set-EnvVar "SITE_URL" $PublicUrl
    Set-EnvVar "ENABLE_EMAIL_AUTOCONFIRM" "true"
    Set-EnvVar "DISABLE_SIGNUP" "false"

    [System.IO.File]::WriteAllLines((Join-Path $DockerDir ".env"), $EnvLines, [System.Text.UTF8Encoding]::new($false))

    Write-Host "[3/5] Levantando contenedores Supabase (PostgreSQL, GoTrue, PostgREST, Realtime, Storage, Kong) ..."
    docker compose pull
    if ($LASTEXITCODE -ne 0) { throw "Error descargando imagenes Docker." }
    docker compose up -d
    if ($LASTEXITCODE -ne 0) { throw "Error iniciando contenedores Supabase." }

    Write-Host "[4/5] Esperando a que PostgreSQL este listo ..."
    $ready = $false
    for ($i = 0; $i -lt 40; $i++) {
        docker compose exec -T db pg_isready -U postgres | Out-Null
        if ($LASTEXITCODE -eq 0) {
            $ready = $true
            break
        }
        Start-Sleep -Seconds 3
    }
    if (-not $ready) {
        throw "PostgreSQL no respondio a tiempo."
    }

    Write-Host "[5/5] Aplicando esquema SQL, RLS, RPCs y bucket Storage desde supabase/schema.sql ..."
    $prevOutEnc = $OutputEncoding
    $OutputEncoding = [System.Text.UTF8Encoding]::new($false)
    try {
        $sqlRaw = [System.IO.File]::ReadAllText($SchemaFile, [System.Text.UTF8Encoding]::new($false))
        $sqlRaw | docker compose exec -T db psql -U postgres -d postgres -v ON_ERROR_STOP=1
        if ($LASTEXITCODE -ne 0) {
            throw "Fallo al aplicar supabase/schema.sql"
        }
    } finally {
        $OutputEncoding = $prevOutEnc
    }

    Write-Host ""
    Write-Host "====================================================================="
    Write-Host "  SUPABASE LISTO PARA DEPTBOARD"
    Write-Host "====================================================================="
    Write-Host "Copia estos 2 valores en el panel Secrets de AI Studio:"
    Write-Host ""
    Write-Host "SUPABASE_URL=$PublicUrl"
    Write-Host "SUPABASE_ANON_KEY=$AnonKey"
    Write-Host ""
    Write-Host "Panel Supabase Studio: $PublicUrl"
    Write-Host "Usuario Studio: deptboard_admin"
    Write-Host "Contrasena Studio: $DashboardPassword"
    Write-Host "====================================================================="
} finally {
    Pop-Location
}
