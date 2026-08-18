#!/usr/bin/env bash
#
# Starts the URL Shortener (macOS / Linux). Mirrors run.ps1 / run.cmd on Windows.
#
#   ./run.sh                # no Docker (default): embedded PostgreSQL, in-memory
#                           # rate limiter, synchronous analytics ('local' profile).
#
#   FULL_STACK=1 ./run.sh   # full stack: start Postgres/Redis/Kafka via Docker
#                           # Compose and run the app against them ('full' profile).
#
# Useful overrides:
#   SPRING_PROFILE   override the Spring profile (default: local, or full)
#   BACKEND_CMD      override how the app is started
#   APP_URL          default http://localhost:8080
#   OPEN_BROWSER     set to "false" to not open a browser
#   COMPOSE_PROFILE  e.g. "observability" to also start Grafana (with FULL_STACK)
#
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

FULL_STACK="${FULL_STACK:-}"
COMPOSE_PROFILE="${COMPOSE_PROFILE:-}"
OPEN_BROWSER="${OPEN_BROWSER:-true}"
APP_URL="${APP_URL:-http://localhost:8080}"

full_stack_enabled() { [[ "$FULL_STACK" =~ ^(1|true|yes|on)$ ]]; }

if full_stack_enabled; then
  SPRING_PROFILE="${SPRING_PROFILE:-full}"
else
  SPRING_PROFILE="${SPRING_PROFILE:-local}"
fi
BACKEND_CMD="${BACKEND_CMD:-mvn spring-boot:run -Dspring-boot.run.profiles=$SPRING_PROFILE}"

cleanup() {
  if [[ -n "${BACKEND_PID:-}" ]] && kill -0 "$BACKEND_PID" 2>/dev/null; then
    kill "$BACKEND_PID" 2>/dev/null || true
  fi
}
trap cleanup EXIT INT TERM

# TCP check that works whether or not netcat is installed.
port_open() {
  local host="$1" port="$2"
  if command -v nc >/dev/null 2>&1; then
    nc -z "$host" "$port" >/dev/null 2>&1
  else
    (exec 3<>"/dev/tcp/$host/$port") >/dev/null 2>&1
  fi
}

wait_for_port() {
  local host="$1" port="$2" label="$3" retries="${4:-120}"
  echo "Waiting for $label on $host:$port..."
  until port_open "$host" "$port"; do
    retries=$((retries - 1))
    if [[ "$retries" -le 0 ]]; then
      echo "Timed out waiting for $label on $host:$port" >&2
      exit 1
    fi
    sleep 1
  done
}

# Prefer a real readiness signal (health = UP) over a raw open port.
wait_for_health() {
  local url="$1" retries="${2:-180}"
  command -v curl >/dev/null 2>&1 || return 1
  echo "Waiting for backend health at $url/actuator/health..."
  until curl -fsS "$url/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; do
    retries=$((retries - 1))
    if [[ "$retries" -le 0 ]]; then
      echo "Timed out waiting for backend health" >&2
      return 1
    fi
    sleep 1
  done
}

open_browser() {
  local url="$1"
  if command -v xdg-open >/dev/null 2>&1; then
    xdg-open "$url" >/dev/null 2>&1 || true
  elif command -v open >/dev/null 2>&1; then
    open "$url" || true
  fi
}

if full_stack_enabled; then
  echo "Starting infrastructure services with Docker Compose..."
  if [[ -n "$COMPOSE_PROFILE" ]]; then
    docker compose --profile "$COMPOSE_PROFILE" up -d
  else
    docker compose up -d
  fi
  wait_for_port localhost 5432 "Postgres"
  wait_for_port localhost 6379 "Redis"
  wait_for_port localhost 9092 "Kafka"
else
  echo "Running without Docker (embedded PostgreSQL, no Redis/Kafka)."
  echo "The first run downloads a small PostgreSQL binary; first boot takes ~30s."
fi

echo "Starting backend (profile: $SPRING_PROFILE)..."
bash -lc "$BACKEND_CMD" &
BACKEND_PID=$!

# Fall back to a port check if curl is unavailable.
if ! wait_for_health "$APP_URL"; then
  wait_for_port localhost 8080 "Backend"
fi

echo "Backend is ready at $APP_URL"
if [[ "$OPEN_BROWSER" == "true" ]]; then
  echo "Opening the dashboard in your default browser..."
  open_browser "$APP_URL"
fi

wait "$BACKEND_PID"
