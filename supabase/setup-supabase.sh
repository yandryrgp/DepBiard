#!/usr/bin/env bash
set -euo pipefail

# =====================================================================
# DeptBoard — Instalador automático de Supabase Autohospedado (Docker)
# Genera secretos criptográficos, claves JWT ANON/SERVICE_ROLE, levanta
# los contenedores oficiales de Supabase, aplica supabase/schema.sql
# e imprime el enlace SUPABASE_URL y SUPABASE_ANON_KEY para AI Studio.
#
# Uso:
#   bash supabase/setup-supabase.sh [URL_PUBLICA_O_IP]
# Ejemplo en red local:
#   bash supabase/setup-supabase.sh http://192.168.1.50:8000
# Ejemplo en VPS con dominio HTTPS:
#   bash supabase/setup-supabase.sh https://supabase.midominio.cu
# =====================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="${SCRIPT_DIR}/docker-stack"
SCHEMA_FILE="${SCRIPT_DIR}/schema.sql"

for cmd in git docker openssl awk tr base64; do
    if ! command -v "$cmd" >/dev/null 2>&1; then
        echo "Error: falta el comando requerido '$cmd'. Instálalo antes de continuar." >&2
        exit 1
    fi
done

if ! docker compose version >/dev/null 2>&1; then
    echo "Error: 'docker compose' (plugin v2) no está disponible." >&2
    exit 1
fi

if [[ ! -f "$SCHEMA_FILE" ]]; then
    echo "Error: no se encontró $SCHEMA_FILE" >&2
    exit 1
fi

DEFAULT_IP="$(hostname -I 2>/dev/null | awk '{print $1}' || true)"
if [[ -z "$DEFAULT_IP" ]]; then
    DEFAULT_IP="127.0.0.1"
fi

PUBLIC_URL="${1:-http://${DEFAULT_IP}:8000}"
PUBLIC_URL="${PUBLIC_URL%/}"

b64url() {
    openssl base64 -A | tr '+/' '-_' | tr -d '='
}

sign_jwt() {
    local role="$1"
    local secret="$2"
    local iat exp header payload unsigned sig
    iat="$(date +%s)"
    exp="$((iat + 315360000))" # 10 años
    header='{"alg":"HS256","typ":"JWT"}'
    payload="{\"role\":\"${role}\",\"iss\":\"supabase\",\"iat\":${iat},\"exp\":${exp}}"
    unsigned="$(printf '%s' "$header" | b64url).$(printf '%s' "$payload" | b64url)"
    sig="$(printf '%s' "$unsigned" | openssl dgst -sha256 -hmac "$secret" -binary | b64url)"
    printf '%s.%s' "$unsigned" "$sig"
}

echo "[1/5] Descargando configuración oficial Docker de Supabase en $DEPLOY_DIR ..."
if [[ ! -d "$DEPLOY_DIR/.git" ]]; then
    git clone --depth 1 --filter=blob:none --sparse https://github.com/supabase/supabase "$DEPLOY_DIR"
    git -C "$DEPLOY_DIR" sparse-checkout set docker
fi

cd "$DEPLOY_DIR/docker"

if [[ ! -f .env ]]; then
    cp .env.example .env
fi

POSTGRES_PASSWORD="$(openssl rand -hex 20)"
JWT_SECRET="$(openssl rand -hex 32)"
DASHBOARD_PASSWORD="$(openssl rand -hex 12)"
SECRET_KEY_BASE="$(openssl rand -hex 32)"
VAULT_ENC_KEY="$(openssl rand -hex 16)"
ANON_KEY="$(sign_jwt "anon" "$JWT_SECRET")"
SERVICE_ROLE_KEY="$(sign_jwt "service_role" "$JWT_SECRET")"

set_env() {
    local key="$1"
    local val="$2"
    if grep -q "^${key}=" .env; then
        awk -v k="$key" -v v="$val" '
            BEGIN { FS=OFS="=" }
            $1 == k { print k, v; next }
            { print }
        ' .env > .env.tmp && mv .env.tmp .env
    else
        printf '%s=%s\n' "$key" "$val" >> .env
    fi
}

echo "[2/5] Configurando credenciales y autoconsentimiento GoTrue en .env ..."
set_env "POSTGRES_PASSWORD" "$POSTGRES_PASSWORD"
set_env "JWT_SECRET" "$JWT_SECRET"
set_env "ANON_KEY" "$ANON_KEY"
set_env "SERVICE_ROLE_KEY" "$SERVICE_ROLE_KEY"
set_env "DASHBOARD_USERNAME" "deptboard_admin"
set_env "DASHBOARD_PASSWORD" "$DASHBOARD_PASSWORD"
set_env "SECRET_KEY_BASE" "$SECRET_KEY_BASE"
set_env "VAULT_ENC_KEY" "$VAULT_ENC_KEY"
set_env "API_EXTERNAL_URL" "$PUBLIC_URL"
set_env "SUPABASE_PUBLIC_URL" "$PUBLIC_URL"
set_env "SITE_URL" "$PUBLIC_URL"
set_env "ENABLE_EMAIL_AUTOCONFIRM" "true"
set_env "DISABLE_SIGNUP" "false"

echo "[3/5] Levantando contenedores Supabase (PostgreSQL, GoTrue, PostgREST, Realtime, Storage, Kong) ..."
docker compose pull
docker compose up -d

echo "[4/5] Esperando a que PostgreSQL esté listo ..."
for i in $(seq 1 40); do
    if docker compose exec -T db pg_isready -U postgres >/dev/null 2>&1; then
        break
    fi
    sleep 3
done

echo "[5/5] Aplicando esquema SQL, RLS, RPCs y bucket Storage desde supabase/schema.sql ..."
docker compose exec -T db psql -U postgres -d postgres -v ON_ERROR_STOP=1 < "$SCHEMA_FILE"

echo ""
echo "====================================================================="
echo "  SUPABASE LISTO PARA DEPTBOARD"
echo "====================================================================="
echo "Copia estos 2 valores en el panel Secrets de AI Studio:"
echo ""
echo "SUPABASE_URL=${PUBLIC_URL}"
echo "SUPABASE_ANON_KEY=${ANON_KEY}"
echo ""
echo "Panel Supabase Studio: ${PUBLIC_URL} (si usas el puerto 8000 de Kong)"
echo "Usuario Studio: deptboard_admin"
echo "Contraseña Studio: ${DASHBOARD_PASSWORD}"
echo "====================================================================="
