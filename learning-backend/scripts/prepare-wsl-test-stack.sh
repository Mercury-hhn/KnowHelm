#!/usr/bin/env bash
set -euo pipefail

PG_PORT="${PG_PORT:-55432}"
REDIS_PORT="${REDIS_PORT:-56379}"
DB_NAME="${DB_NAME:-learning_test}"
RESET_DB=0
WITH_SEED=1
ROOT="${WSL_TEST_ROOT:-$HOME/.codex-learning-test}"
PG_BIN="${PG_BIN:-/usr/lib/postgresql/15/bin}"

for arg in "$@"; do
  case "$arg" in
    --reset-db)
      RESET_DB=1
      ;;
    --no-seed)
      WITH_SEED=0
      ;;
    *)
      echo "Unknown argument: $arg" >&2
      exit 1
      ;;
  esac
done

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
SCHEMA_SNAPSHOT="$BACKEND_ROOT/db/schema-all.sql"
TEST_SEED="$BACKEND_ROOT/db/test-data.sql"
MIGRATION_DIR="$BACKEND_ROOT/src/main/resources/db/migration"
PGDATA="$ROOT/postgres"
PGSOCK="$ROOT/run"
REDIS_DIR="$ROOT/redis"
PG_LOG="$ROOT/postgres.log"

mkdir -p "$ROOT" "$PGSOCK" "$REDIS_DIR"

if [[ ! -x "$PG_BIN/initdb" || ! -x "$PG_BIN/pg_ctl" || ! -x "$PG_BIN/psql" ]]; then
  echo "PostgreSQL binaries not found under $PG_BIN" >&2
  exit 1
fi

if [[ ! -f "$PGDATA/PG_VERSION" ]]; then
  mkdir -p "$PGDATA"
  "$PG_BIN/initdb" -D "$PGDATA" -U postgres -A trust --encoding=UTF8 --no-locale >/dev/null
  cat >> "$PGDATA/postgresql.conf" <<EOF
port = $PG_PORT
listen_addresses = '127.0.0.1'
unix_socket_directories = '$PGSOCK'
EOF
fi

if ! "$PG_BIN/pg_isready" -h 127.0.0.1 -p "$PG_PORT" -U postgres >/dev/null 2>&1; then
  "$PG_BIN/pg_ctl" -D "$PGDATA" -l "$PG_LOG" start >/dev/null
  for _ in $(seq 1 30); do
    if "$PG_BIN/pg_isready" -h 127.0.0.1 -p "$PG_PORT" -U postgres >/dev/null 2>&1; then
      break
    fi
    sleep 1
  done
fi

if ! "$PG_BIN/pg_isready" -h 127.0.0.1 -p "$PG_PORT" -U postgres >/dev/null 2>&1; then
  echo "PostgreSQL test instance failed to start, see $PG_LOG" >&2
  exit 1
fi

if [[ "$RESET_DB" == "1" ]]; then
  "$PG_BIN/dropdb" -h 127.0.0.1 -p "$PG_PORT" -U postgres --if-exists "$DB_NAME" >/dev/null 2>&1 || true
fi

if ! "$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U postgres -d postgres -Atqc "SELECT 1 FROM pg_database WHERE datname = '$DB_NAME'" | grep -q 1; then
  "$PG_BIN/createdb" -h 127.0.0.1 -p "$PG_PORT" -U postgres "$DB_NAME"
fi

"$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -c "CREATE EXTENSION IF NOT EXISTS vector;" >/dev/null

if [[ ! -f "$SCHEMA_SNAPSHOT" ]]; then
  echo "Schema snapshot not found: $SCHEMA_SNAPSHOT" >&2
  exit 1
fi

"$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -f "$SCHEMA_SNAPSHOT" >/dev/null

for migration in \
  "$MIGRATION_DIR/V2__add_notice_priority.sql" \
  "$MIGRATION_DIR/V3__add_admin_settings.sql" \
  "$MIGRATION_DIR/V4__add_ai_assistant_sessions.sql" \
  "$MIGRATION_DIR/V5__add_rag_and_knowledge_runtime.sql" \
  "$MIGRATION_DIR/V6__optimize_rag_and_knowledge_search.sql" \
  "$MIGRATION_DIR/V7__dedupe_knowledge_and_enforce_unique_scope.sql"; do
  if [[ ! -f "$migration" ]]; then
    echo "Migration supplement not found: $migration" >&2
    exit 1
  fi
  "$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -f "$migration" >/dev/null
done

if [[ "$WITH_SEED" == "1" ]]; then
  if [[ ! -f "$TEST_SEED" ]]; then
    echo "Test seed not found: $TEST_SEED" >&2
    exit 1
  fi
  "$PG_BIN/psql" -h 127.0.0.1 -p "$PG_PORT" -U postgres -d "$DB_NAME" -v ON_ERROR_STOP=1 -f "$TEST_SEED" >/dev/null
fi

if ! redis-cli -p "$REDIS_PORT" PING >/dev/null 2>&1; then
  redis-server --port "$REDIS_PORT" --bind 127.0.0.1 --save "" --appendonly no --daemonize yes --dir "$REDIS_DIR" >/dev/null
  sleep 1
fi

if ! redis-cli -p "$REDIS_PORT" PING >/dev/null 2>&1; then
  echo "Redis test instance failed to start on port $REDIS_PORT" >&2
  exit 1
fi

printf 'TEST_DB_URL=jdbc:postgresql://localhost:%s/%s?currentSchema=public\n' "$PG_PORT" "$DB_NAME"
printf 'TEST_DB_USERNAME=postgres\n'
printf 'TEST_DB_PASSWORD=\n'
printf 'TEST_REDIS_HOST=localhost\n'
printf 'TEST_REDIS_PORT=%s\n' "$REDIS_PORT"
printf 'TEST_REDIS_PASSWORD=\n'
printf 'TEST_AI_MOCK_ENABLED=true\n'
