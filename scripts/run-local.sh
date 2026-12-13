#!/usr/bin/env bash
# Runs the whole app on this machine for a manual check, with memory capped, and loads demo data.
#   ./scripts/run-local.sh start   Postgres (512 MB) + backend (512 MB heap) + frontend dev server, then demo data
#   ./scripts/run-local.sh stop    stops all three (Postgres data is kept; wipe it with: cd backend && docker compose down -v)
# Open http://localhost:5173 and log in with a demo phone (printed at the end) and OTP 123456.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
RUN="$ROOT/backend/target/local-run"
mkdir -p "$RUN"

say()  { printf '\n\033[1m==> %s\033[0m\n' "$1"; }
fail() { printf '\033[31mFAILED: %s\033[0m\n' "$1"; exit 1; }

stop_all() {
  for name in frontend backend; do
    if [ -f "$RUN/$name.pid" ]; then
      kill "$(cat "$RUN/$name.pid")" 2>/dev/null || true
      rm -f "$RUN/$name.pid"
      echo "Stopped $name"
    fi
  done
  (cd "$ROOT/backend" && docker compose down) || true
}

if [ "${1:-start}" = "stop" ]; then
  say "Stopping CT"
  stop_all
  exit 0
fi

say "Checking tools"
# The java on PATH may be older than 21 even when Maven builds with 21, so pick a 21+ runtime explicitly.
JAVA_BIN=""
for home in "${JAVA_HOME:-}" "$(/usr/libexec/java_home -v 21+ 2>/dev/null || true)"; do
  [ -n "$home" ] && [ -x "$home/bin/java" ] || continue
  ver=$("$home/bin/java" -version 2>&1 | awk -F'"' '/version/ {split($2, v, "."); print v[1]}')
  [ "${ver:-0}" -ge 21 ] && { JAVA_BIN="$home/bin/java"; break; }
done
[ -n "$JAVA_BIN" ] || fail "Java 21+ not found (brew install openjdk@21, then set JAVA_HOME)"
echo "Java: $JAVA_BIN"
command -v mvn >/dev/null || fail "Maven not found (brew install maven)"
command -v docker >/dev/null && docker info >/dev/null 2>&1 || fail "Docker Desktop is not running"
# Vite 8 needs Node 22.12+. If the default node is older and nvm is installed, use (or add) Node 22 for this run only.
node_ok() { command -v node >/dev/null && node -e 'const [a,b]=process.versions.node.split(".").map(Number);process.exit(a>22||(a===22&&b>=12)?0:1)'; }
if ! node_ok && [ -s "$HOME/.nvm/nvm.sh" ]; then
  . "$HOME/.nvm/nvm.sh"
  nvm use 22 >/dev/null 2>&1 || nvm install 22 >/dev/null
fi
node_ok || fail "Node.js 22.12+ needed, found $(node -v 2>/dev/null || echo none) (brew install node@22, or nvm install 22)"
echo "Node: $(node -v)"
# Your ~/.npmrc may hold a token for a private registry; the frontend only needs the public one.
export NPM_CONFIG_USERCONFIG=/dev/null NPM_CONFIG_REGISTRY=https://registry.npmjs.org/

# Own port, so a Postgres already installed on this machine (usually on 5432) doesn't get in the way.
export CT_DB_PORT="${CT_DB_PORT:-55432}"
export DB_URL="jdbc:postgresql://localhost:${CT_DB_PORT}/ct"
# Backend port (8080 is often taken by other local apps). The frontend proxy and demo data follow it.
export SERVER_PORT="${SERVER_PORT:-8081}"
export CT_API="http://localhost:${SERVER_PORT}"

say "Starting Postgres on :${CT_DB_PORT} (512 MB, 1 CPU)"
(cd "$ROOT/backend" && docker compose up -d --wait)

say "Building the backend (tests skipped; run backend/local-check.sh for those)"
(cd "$ROOT/backend" && mvn -B -q -DskipTests package)
JAR=$(ls "$ROOT"/backend/target/ct-*.jar | grep -v plain | head -1)

say "Starting the backend on :${SERVER_PORT} (heap 512 MB)"
[ -f "$RUN/backend.pid" ] && kill "$(cat "$RUN/backend.pid")" 2>/dev/null || true
# A fixed local secret keeps you logged in across restarts. Never use it anywhere else.
export APP_JWT_SECRET="${APP_JWT_SECRET:-ct-local-only-secret-0123456789abcdef0123456789}"
nohup "$JAVA_BIN" -Xmx512m -XX:MaxMetaspaceSize=256m -jar "$JAR" > "$RUN/backend.log" 2>&1 &
echo $! > "$RUN/backend.pid"
for _ in $(seq 1 90); do
  curl -fs "$CT_API/health" >/dev/null 2>&1 && break
  kill -0 "$(cat "$RUN/backend.pid")" 2>/dev/null || { tail -30 "$RUN/backend.log"; fail "Backend stopped while starting"; }
  sleep 1
done
curl -fs "$CT_API/health" >/dev/null || fail "Backend didn't answer /health (log: $RUN/backend.log)"

say "Starting the frontend on :5173"
[ -f "$RUN/frontend.pid" ] && kill "$(cat "$RUN/frontend.pid")" 2>/dev/null || true
if [ ! -d "$ROOT/frontend/node_modules" ]; then
  echo "Installing frontend packages (first run only)"
  (cd "$ROOT/frontend" && npm ci > "$RUN/npm-install.log" 2>&1) || { tail -20 "$RUN/npm-install.log"; fail "npm ci failed (log above)"; }
fi
(cd "$ROOT/frontend" && nohup npx vite --port 5173 --strictPort > "$RUN/frontend.log" 2>&1 & echo $! > "$RUN/frontend.pid")
for _ in $(seq 1 30); do curl -fs localhost:5173 >/dev/null 2>&1 && break; sleep 1; done

say "Making 98000 00009 a CT admin (this local database only)"
(cd "$ROOT/backend" && docker compose exec -T postgres psql -q -U ct -d ct -c \
  "UPDATE app_config SET config_value = '+919800000009' WHERE config_key = 'platform.admins' AND config_value = ''")

say "Loading demo data (skipped if it's already there)"
node "$ROOT/scripts/seed-demo.mjs" "$CT_API"

say "CT is running"
cat <<'INFO'
Open http://localhost:5173 — OTP for every login: 123456

  Owner        98765 43210   Siddharth (sees everything)
  Contractor   98111 11111   Mahesh Yadav
  Architect    98222 22222   Neha Kapoor
  Engineer     98333 33333   Rakesh Singh (signs off structure)
  Supervisor   98444 44444   Sunil (checks deliveries)
  Supplier     98555 55555   Ravi Traders (supplier view)
  Supplier 2   98777 77777   Shree Tiles (found in the marketplace)
  CT admin     98000 00009   categories, reported pages, platform log

Stop everything: ./scripts/run-local.sh stop
Logs: backend/target/local-run/
INFO
