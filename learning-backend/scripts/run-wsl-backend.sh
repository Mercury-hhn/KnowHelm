#!/usr/bin/env bash
set -euo pipefail

MODE="check"
DETACH=0
REAL_AI=0
USE_TEST_STACK=0
PROFILE="${SPRING_PROFILES_ACTIVE:-local}"
PORT="${SERVER_PORT:-8080}"
BASE_URL=""

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
REPO_ROOT="$(cd "$BACKEND_ROOT/.." && pwd)"
PID_FILE="$BACKEND_ROOT/.wsl-backend.pid"
LOG_FILE="$BACKEND_ROOT/.wsl-backend.log"

resolve_backend_run_command() {
  local jar
  jar="$(find "$BACKEND_ROOT/target" -maxdepth 1 -type f -name '*.jar' ! -name '*sources*' ! -name '*javadoc*' ! -name 'original-*' | head -n 1)"
  if [[ -n "$jar" ]]; then
    printf "exec java -jar '%s'" "$jar"
    return 0
  fi
  printf "exec mvn spring-boot:run"
}

build_runtime_jar() {
  cd "$BACKEND_ROOT"
  mvn -q -DskipTests clean package spring-boot:repackage
}

usage() {
  cat <<'EOF'
用法：
  run-wsl-backend.sh [--check|--start|--stop|--probe] [--real-ai] [--use-test-stack] [--detach] [--profile local] [--port 8080]

说明：
  --check    检查 DB / Redis / 后端健康状态，以及 Chat / Embedding / RAG 的有效能力矩阵
  --start    启动后端；配合 --detach 可后台启动
  --stop     停止由本脚本后台启动的后端进程
  --probe    对已启动后端执行真实联调探测（登录、AI 助手、题目生成、RAG 搜索）
  --real-ai  强制按真实 AI 模式运行：AI_MOCK_ENABLED=false，RAG_ENABLED=true，并按当前密钥配置计算 Chat/Embedding 开关
  --use-test-stack  运行前自动准备 WSL2 隔离 Postgres/Redis 测试栈，并把 TEST_* 映射到运行时 DB/Redis 配置
EOF
}

is_true() {
  case "${1:-}" in
    1|true|TRUE|True|yes|YES|on|ON) return 0 ;;
    *) return 1 ;;
  esac
}

trim() {
  local value="${1:-}"
  value="${value#"${value%%[![:space:]]*}"}"
  value="${value%"${value##*[![:space:]]}"}"
  printf '%s' "$value"
}

has_text() {
  [[ -n "$(trim "${1:-}")" ]]
}

is_placeholder_value() {
  local value
  value="$(trim "${1:-}")"
  if [[ -z "$value" ]]; then
    return 0
  fi
  value="$(printf '%s' "$value" | tr '[:upper:]' '[:lower:]')"
  case "$value" in
    sk-placeholder|placeholder|changeme|change-me|change_me|example|example-key|test-key|demo-key)
      return 0
      ;;
    your_*|placeholder_*|*_placeholder|*_placeholder_*|sk-test*|test-*|demo-*)
      return 0
      ;;
  esac
  [[ "$value" == *"placeholder"* ]]
}

has_configured_secret() {
  local value="${1:-}"
  if ! has_text "$value"; then
    return 1
  fi
  ! is_placeholder_value "$value"
}

chat_status_reason() {
  if is_true "${AI_MOCK_ENABLED:-false}"; then
    printf 'mock-enabled'
    return 0
  fi
  if ! has_text "${AI_API_KEY:-}"; then
    printf 'missing-ai-key'
    return 0
  fi
  if is_placeholder_value "${AI_API_KEY:-}"; then
    printf 'placeholder-ai-key'
    return 0
  fi
  printf 'configured'
}

load_env_file() {
  local file="$1"
  if [[ -f "$file" ]]; then
    set -a
    # Windows 工作区里的 .env 常为 CRLF，先去掉 \r 再 source，避免变量值尾部污染。
    # shellcheck disable=SC1090
    source /dev/stdin <<<"$(sed 's/\r$//' "$file")"
    set +a
  fi
}

apply_test_stack_overrides() {
  if [[ "$USE_TEST_STACK" != "1" ]]; then
    return 0
  fi
  local line key value
  while IFS='=' read -r key value; do
    case "$key" in
      TEST_DB_URL)
        DB_URL="$value"
        ;;
      TEST_DB_USERNAME)
        DB_USERNAME="$value"
        ;;
      TEST_DB_PASSWORD)
        DB_PASSWORD="$value"
        ;;
      TEST_REDIS_HOST)
        REDIS_HOST="$value"
        ;;
      TEST_REDIS_PORT)
        REDIS_PORT="$value"
        ;;
      TEST_REDIS_PASSWORD)
        REDIS_PASSWORD="$value"
        ;;
      TEST_AI_MOCK_ENABLED)
        AI_MOCK_ENABLED="$value"
        ;;
    esac
  done < <(bash "$SCRIPT_DIR/prepare-wsl-test-stack.sh")
}

compute_chat_enabled() {
  if is_true "${AI_MOCK_ENABLED:-false}"; then
    return 1
  fi
  has_configured_secret "${AI_API_KEY:-}"
}

compute_embedding_enabled() {
  if ! is_true "${RAG_ENABLED:-true}"; then
    return 1
  fi
  if has_configured_secret "${EMBEDDING_API_KEY:-}"; then
    return 0
  fi
  if ! has_configured_secret "${AI_API_KEY:-}"; then
    return 1
  fi
  local ai_base embedding_base
  ai_base="$(trim "${AI_BASE_URL:-https://api.deepseek.com}")"
  embedding_base="$(trim "${EMBEDDING_BASE_URL:-https://dashscope.aliyuncs.com/compatible-mode}")"
  [[ -n "$ai_base" && "$ai_base" == "$embedding_base" ]]
}

embedding_status_reason() {
  if ! is_true "${RAG_ENABLED:-true}"; then
    printf 'rag-disabled'
    return 0
  fi
  if has_configured_secret "${EMBEDDING_API_KEY:-}"; then
    printf 'embedding-key-configured'
    return 0
  fi
  if has_text "${EMBEDDING_API_KEY:-}" && is_placeholder_value "${EMBEDDING_API_KEY:-}"; then
    printf 'placeholder-embedding-key'
    return 0
  fi
  if ! has_text "${AI_API_KEY:-}"; then
    printf 'missing-ai-key'
    return 0
  fi
  if is_placeholder_value "${AI_API_KEY:-}"; then
    printf 'placeholder-ai-key'
    return 0
  fi
  local ai_base embedding_base
  ai_base="$(trim "${AI_BASE_URL:-https://api.deepseek.com}")"
  embedding_base="$(trim "${EMBEDDING_BASE_URL:-https://dashscope.aliyuncs.com/compatible-mode}")"
  if [[ -z "$ai_base" || -z "$embedding_base" ]]; then
    printf 'missing-provider-base-url'
    return 0
  fi
  if [[ "$ai_base" != "$embedding_base" ]]; then
    printf 'provider-base-mismatch'
    return 0
  fi
  printf 'configured'
}

extract_db_host_port() {
  python3 - "$DB_URL" <<'PY'
import re, sys
value = sys.argv[1] if len(sys.argv) > 1 else ""
match = re.match(r"jdbc:postgresql://([^:/?]+)(?::(\d+))?/([^?]+)", value or "")
if not match:
    print("localhost 5432")
else:
    host = match.group(1)
    port = match.group(2) or "5432"
    print(f"{host} {port}")
PY
}

check_tcp() {
  python3 - "$1" "$2" <<'PY'
import socket, sys
host = sys.argv[1]
port = int(sys.argv[2])
sock = socket.socket()
sock.settimeout(2.0)
try:
    sock.connect((host, port))
    print("ok")
except Exception:
    print("fail")
    sys.exit(1)
finally:
    sock.close()
PY
}

wait_for_http() {
  local target="$1"
  local attempts="${2:-60}"
  for _ in $(seq 1 "$attempts"); do
    if curl -fsS "$target" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  return 1
}

wait_for_http_ready() {
  local target="$1"
  local attempts="${2:-60}"
  for _ in $(seq 1 "$attempts"); do
    if curl -sS -o /dev/null "$target" >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  return 1
}

json_read() {
  local expr="$1"
  local payload="${2:-}"
  if [[ -z "$payload" ]]; then
    payload="$(cat)"
  fi
  python3 -c '
import json
import sys

expr = sys.argv[1]
payload = sys.argv[2]
data = json.loads(payload)
current = data
for part in expr.split("."):
    if not part:
        continue
    if isinstance(current, dict):
        current = current.get(part)
    else:
        current = None
        break
if isinstance(current, (dict, list)):
    print(json.dumps(current, ensure_ascii=False))
elif current is None:
    sys.exit(1)
else:
    print(current)
' "$expr" "$payload"
}

print_status() {
  local chat_flag="false"
  local embedding_flag="false"
  if compute_chat_enabled; then
    chat_flag="true"
  fi
  if compute_embedding_enabled; then
    embedding_flag="true"
  fi
  local db_host db_port redis_host redis_port
  read -r db_host db_port < <(extract_db_host_port)
  redis_host="${REDIS_HOST:-localhost}"
  redis_port="${REDIS_PORT:-6379}"
  printf 'PROFILE=%s\n' "$PROFILE"
  printf 'SERVER_PORT=%s\n' "$PORT"
  printf 'USE_TEST_STACK=%s\n' "$USE_TEST_STACK"
  printf 'AI_MOCK_ENABLED=%s\n' "${AI_MOCK_ENABLED:-false}"
  printf 'RAG_ENABLED=%s\n' "${RAG_ENABLED:-true}"
  printf 'CHAT_ENABLED=%s\n' "$chat_flag"
  printf 'CHAT_REASON=%s\n' "$(chat_status_reason)"
  printf 'EMBEDDING_ENABLED=%s\n' "$embedding_flag"
  printf 'EMBEDDING_REASON=%s\n' "$(embedding_status_reason)"
  printf 'DB_TARGET=%s:%s\n' "$db_host" "$db_port"
  printf 'REDIS_TARGET=%s:%s\n' "$redis_host" "$redis_port"
}

apply_runtime_overrides() {
  export_or_unset() {
    local name="$1"
    local value="${!name-}"
    if [[ -n "${value:-}" ]]; then
      export "$name=$value"
    else
      unset "$name"
    fi
  }

  export SPRING_PROFILES_ACTIVE="$PROFILE"
  export SERVER_PORT="$PORT"
  export_or_unset DB_URL
  export_or_unset DB_USERNAME
  export_or_unset DB_PASSWORD
  export_or_unset REDIS_HOST
  export_or_unset REDIS_PORT
  export_or_unset REDIS_PASSWORD
  export_or_unset AI_BASE_URL
  export_or_unset AI_API_KEY
  export_or_unset AI_MODEL
  export_or_unset EMBEDDING_BASE_URL
  export_or_unset EMBEDDING_API_KEY
  export_or_unset EMBEDDING_MODEL
  if [[ "$REAL_AI" == "1" ]]; then
    export AI_MOCK_ENABLED=false
    export RAG_ENABLED=true
  fi
  if compute_chat_enabled; then
    export SPRING_AI_OPENAI_CHAT_ENABLED=true
    export SPRING_AI_OPENAI_ENABLED=true
  else
    export SPRING_AI_OPENAI_CHAT_ENABLED=false
    export SPRING_AI_OPENAI_ENABLED=false
  fi
  if compute_embedding_enabled; then
    export SPRING_AI_OPENAI_EMBEDDING_ENABLED=true
  else
    export SPRING_AI_OPENAI_EMBEDDING_ENABLED=false
  fi
}

is_pid_alive() {
  local pid="$1"
  [[ -n "$pid" ]] && kill -0 "$pid" >/dev/null 2>&1
}

do_check() {
  apply_runtime_overrides
  print_status
  local db_host db_port redis_host redis_port
  read -r db_host db_port < <(extract_db_host_port)
  redis_host="${REDIS_HOST:-localhost}"
  redis_port="${REDIS_PORT:-6379}"

  if check_tcp "$db_host" "$db_port" >/dev/null 2>&1; then
    echo "DB_STATUS=ok"
  else
    echo "DB_STATUS=fail"
  fi
  if check_tcp "$redis_host" "$redis_port" >/dev/null 2>&1; then
    echo "REDIS_STATUS=ok"
  else
    echo "REDIS_STATUS=fail"
  fi

  local health_url="${BASE_URL:-http://127.0.0.1:$PORT}/actuator/health"
  if curl -sS -o /dev/null "$health_url" >/dev/null 2>&1; then
    echo "BACKEND_HTTP=up"
  else
    echo "BACKEND_HTTP=down"
  fi
  if curl -fsS "$health_url" >/dev/null 2>&1; then
    echo "BACKEND_HEALTH=ok"
  else
    echo "BACKEND_HEALTH=down"
  fi
}

do_start() {
  apply_runtime_overrides
  mkdir -p "$BACKEND_ROOT"
  cd "$BACKEND_ROOT"
  build_runtime_jar
  local run_cmd
  run_cmd="$(resolve_backend_run_command)"
  if [[ "$DETACH" == "1" ]]; then
    local pid
    if command -v setsid >/dev/null 2>&1; then
      setsid bash -lc "cd '$BACKEND_ROOT' && $run_cmd" >"$LOG_FILE" 2>&1 < /dev/null &
    else
      nohup bash -lc "cd '$BACKEND_ROOT' && $run_cmd" >"$LOG_FILE" 2>&1 < /dev/null &
    fi
    pid="$!"
    echo "$pid" >"$PID_FILE"
    if wait_for_http_ready "http://127.0.0.1:$PORT/actuator/health" 90; then
      if wait_for_http "http://127.0.0.1:$PORT/actuator/health" 1; then
        echo "Backend started in background and actuator health is UP. pid=$pid log=$LOG_FILE"
      else
        echo "Backend is listening in background, but actuator health is not UP. pid=$pid log=$LOG_FILE"
      fi
      return 0
    fi
    if is_pid_alive "$pid"; then
      echo "Backend process is running but actuator health is not UP yet. pid=$pid log=$LOG_FILE" >&2
      return 0
    fi
    echo "Backend failed to stay alive. See $LOG_FILE" >&2
    return 1
  fi
  exec bash -lc "cd '$BACKEND_ROOT' && $run_cmd"
}

do_stop() {
  if [[ ! -f "$PID_FILE" ]]; then
    echo "No pid file found: $PID_FILE"
    return 0
  fi
  local pid
  pid="$(cat "$PID_FILE")"
  if [[ -n "$pid" ]] && kill -0 "$pid" >/dev/null 2>&1; then
    kill "$pid"
    echo "Stopped backend pid=$pid"
  else
    echo "Backend process already stopped."
  fi
  rm -f "$PID_FILE"
}

probe_login() {
  local account="$1"
  local password="$2"
  local response
  response="$(curl -sS -H 'Content-Type: application/json' \
    -d "{\"account\":\"$account\",\"password\":\"$password\"}" \
    "${BASE_URL}/api/auth/password/login")" || {
      echo "LOGIN_FAIL account=$account msg=transport-error" >&2
      return 1
    }
  local code
  code="$(json_read "code" "$response" 2>/dev/null || echo unknown)"
  if [[ "$code" != "0" ]]; then
    local msg
    msg="$(json_read "msg" "$response" 2>/dev/null || echo unknown)"
    echo "LOGIN_FAIL account=$account msg=$msg" >&2
    return 1
  fi
  json_read "data.accessToken" "$response"
}

probe_api() {
  local name="$1"
  local token="$2"
  local method="$3"
  local url="$4"
  local body="${5:-}"
  local response
  if [[ "$method" == "GET" ]]; then
    response="$(curl -sS -H "Authorization: Bearer $token" "$url")" || {
      echo "$name=fail msg=transport-error"
      return 1
    }
  else
    response="$(curl -sS -H "Authorization: Bearer $token" -H 'Content-Type: application/json' -X "$method" -d "$body" "$url")" || {
      echo "$name=fail msg=transport-error"
      return 1
    }
  fi
  local code
  code="$(json_read "code" "$response" 2>/dev/null || echo unknown)"
  if [[ "$code" != "0" ]]; then
    echo "$name=fail msg=$(json_read "msg" "$response" 2>/dev/null || echo unknown)"
    return 1
  fi
  echo "$name=ok"
  return 0
}

probe_ai_grade() {
  local teacher_token="$1"
  probe_api "AI_GRADE" "$teacher_token" "POST" "$BASE_URL/api/ai/grade" \
    '{"assignmentId":1,"userId":3,"content":"监督学习通过标注数据训练模型。线性回归最小化损失函数。","rubric":"概念准确，结构清晰，术语规范。","maxScore":100}'
}

probe_knowledge_graph() {
  local teacher_token="$1"
  local extract_body extract_response code extraction_token save_body save_response search_response
  extract_body='{"courseId":5,"content":"监督学习是机器学习的重要范式，线性回归是常见算法，损失函数用于优化模型。"}'
  extract_response="$(curl -sS -H "Authorization: Bearer $teacher_token" -H 'Content-Type: application/json' \
    -X POST -d "$extract_body" "$BASE_URL/api/knowledge-graph/extract")" || {
      echo "KNOWLEDGE_GRAPH=fail msg=transport-error"
      return 1
    }
  code="$(json_read "code" "$extract_response" 2>/dev/null || echo unknown)"
  if [[ "$code" != "0" ]]; then
    echo "KNOWLEDGE_GRAPH=fail msg=$(json_read "msg" "$extract_response" 2>/dev/null || echo unknown)"
    return 1
  fi
  extraction_token="$(json_read "data.extractionToken" "$extract_response" 2>/dev/null || true)"
  if [[ -z "$extraction_token" ]]; then
    echo "KNOWLEDGE_GRAPH=fail msg=missing-extraction-token"
    return 1
  fi
  save_body="$(python3 - "$extract_response" <<'PY'
import json, sys
payload = json.loads(sys.argv[1])
data = payload["data"]
print(json.dumps({
    "courseId": 5,
    "entities": data.get("entities", []),
    "relations": data.get("relations", []),
    "mock": False,
    "extractionToken": data.get("extractionToken"),
    "sectionId": 501
}, ensure_ascii=False))
PY
)"
  save_response="$(curl -sS -H "Authorization: Bearer $teacher_token" -H 'Content-Type: application/json' \
    -X POST -d "$save_body" "$BASE_URL/api/knowledge-graph/save")" || {
      echo "KNOWLEDGE_GRAPH=fail msg=save-transport-error"
      return 1
    }
  code="$(json_read "code" "$save_response" 2>/dev/null || echo unknown)"
  if [[ "$code" != "0" ]]; then
    echo "KNOWLEDGE_GRAPH=fail msg=$(json_read "msg" "$save_response" 2>/dev/null || echo unknown)"
    return 1
  fi
  search_response="$(curl -sS -H "Authorization: Bearer $teacher_token" \
    "$BASE_URL/api/knowledge-graph/search?courseId=5&query=%E7%9B%91%E7%9D%A3%E5%AD%A6%E4%B9%A0&limit=3")" || {
      echo "KNOWLEDGE_GRAPH=fail msg=search-transport-error"
      return 1
    }
  code="$(json_read "code" "$search_response" 2>/dev/null || echo unknown)"
  if [[ "$code" != "0" ]]; then
    echo "KNOWLEDGE_GRAPH=fail msg=$(json_read "msg" "$search_response" 2>/dev/null || echo unknown)"
    return 1
  fi
  echo "KNOWLEDGE_GRAPH=ok"
}

do_probe() {
  apply_runtime_overrides
  BASE_URL="${BASE_URL:-http://127.0.0.1:$PORT}"
  if ! wait_for_http_ready "$BASE_URL/actuator/health" 5 >/dev/null; then
    echo "HEALTH_NOTE=actuator-endpoint-unreachable"
  elif ! wait_for_http "$BASE_URL/actuator/health" 1 >/dev/null; then
    echo "HEALTH_NOTE=actuator-health-not-up"
  fi

  local student_token teacher_token
  student_token="$(probe_login "student_demo" "Student#12345")"
  teacher_token="$(probe_login "teacher_demo" "Teacher#12345")"
  local failed=0

  if compute_chat_enabled; then
    probe_api "AI_CHAT" "$student_token" "POST" "$BASE_URL/api/ai/assistant/chat" \
      '{"courseId":5,"message":"请用一句话概括监督学习。","history":[]}' || failed=1
    probe_api "AI_QUIZ" "$teacher_token" "POST" "$BASE_URL/api/ai/quiz/generate" \
      '{"sectionId":501,"types":["choice"],"count":1,"difficulty":"easy","autoValidate":true}' || failed=1
    probe_ai_grade "$teacher_token" || failed=1
    probe_knowledge_graph "$teacher_token" || failed=1
  else
    local chat_reason
    chat_reason="$(chat_status_reason)"
    echo "AI_CHAT=fail msg=chat-unconfigured:$chat_reason"
    echo "AI_QUIZ=fail msg=chat-unconfigured:$chat_reason"
    echo "AI_GRADE=fail msg=chat-unconfigured:$chat_reason"
    echo "KNOWLEDGE_GRAPH=fail msg=chat-unconfigured:$chat_reason"
    failed=1
  fi
  probe_api "RAG_SEARCH" "$student_token" "GET" \
    "$BASE_URL/api/rag/search?query=%E7%9B%91%E7%9D%A3%E5%AD%A6%E4%B9%A0&courseId=5&limit=2" || failed=1

  return "$failed"
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --check)
      MODE="check"
      ;;
    --start)
      MODE="start"
      ;;
    --stop)
      MODE="stop"
      ;;
    --probe)
      MODE="probe"
      ;;
    --real-ai)
      REAL_AI=1
      ;;
    --use-test-stack)
      USE_TEST_STACK=1
      ;;
    --detach)
      DETACH=1
      ;;
    --profile)
      PROFILE="$2"
      shift
      ;;
    --port)
      PORT="$2"
      shift
      ;;
    --base-url)
      BASE_URL="$2"
      shift
      ;;
    --help|-h)
      usage
      exit 0
      ;;
    *)
      echo "Unknown argument: $1" >&2
      usage
      exit 1
      ;;
  esac
  shift
done

load_env_file "$REPO_ROOT/.env"
load_env_file "$BACKEND_ROOT/.env"
if [[ "$MODE" != "stop" ]]; then
  apply_test_stack_overrides
fi
DB_URL="${DB_URL:-jdbc:postgresql://localhost:5432/learning?currentSchema=public}"
REDIS_HOST="${REDIS_HOST:-localhost}"
REDIS_PORT="${REDIS_PORT:-6379}"
AI_BASE_URL="${AI_BASE_URL:-https://api.deepseek.com}"
EMBEDDING_BASE_URL="${EMBEDDING_BASE_URL:-https://dashscope.aliyuncs.com/compatible-mode}"
BASE_URL="${BASE_URL:-http://127.0.0.1:$PORT}"

case "$MODE" in
  check) do_check ;;
  start) do_start ;;
  stop) do_stop ;;
  probe) do_probe ;;
  *)
    usage
    exit 1
    ;;
esac
