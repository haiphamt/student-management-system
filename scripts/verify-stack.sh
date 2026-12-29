#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

# Use an isolated project, throwaway credentials and a new volume for every run.
export MYSQL_PASSWORD=$(openssl rand -hex 24)
export MYSQL_ROOT_PASSWORD=$(openssl rand -hex 24)
export JWT_SECRET=$(openssl rand -base64 32)
export BOOTSTRAP_ADMIN_USERNAME=ciadmin@qlhs.com
export BOOTSTRAP_ADMIN_NAME="CI Admin"
export BOOTSTRAP_ADMIN_PASSWORD=$(openssl rand -hex 24)
export FLYWAY_LOCATIONS=classpath:db/migration
export MYSQL_PORT=23307 BACKEND_PORT=28081 FRONTEND_PORT=25174
project="atlas-check-$(openssl rand -hex 5)"
compose() {
  docker compose --env-file /dev/null -p "$project" -f compose.yaml -f scripts/compose.check.yaml "$@"
}
trap 'compose down -v --remove-orphans' EXIT
compose up -d --build
node scripts/check-login.mjs http://127.0.0.1:25174
