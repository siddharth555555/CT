#!/usr/bin/env bash
# One-command local setup + test, with memory capped everywhere.
#   1. checks Java 21+, Maven and Docker
#   2. starts Postgres (512 MB / 1 CPU cap, see docker-compose.yml) and waits until healthy
#   3. runs all tests (mvn verify; test JVM capped at 512 MB)
#   4. starts the app against the real Postgres (512 MB heap), checks /health and a login, stops it
#   5. lints and builds the frontend (if npm is installed)
# At the end (pass or fail) the app is stopped and Postgres is shut down; its data is kept.
set -euo pipefail
cd "$(dirname "$0")"

step() { printf '\n\033[1m==> %s\033[0m\n' "$1"; }
fail() { printf '\033[31mFAILED: %s\033[0m\n' "$1"; exit 1; }

step "Checking tools"
command -v java >/dev/null || fail "Java not found. Install JDK 21: brew install openjdk@21"
JAVA_MAJOR=$(java -version 2>&1 | awk -F'"' '/version/ {split($2, v, "."); print v[1]}')
[ "${JAVA_MAJOR:-0}" -ge 21 ] || fail "Java 21+ needed, found $JAVA_MAJOR. Install: brew install openjdk@21 (then set JAVA_HOME)"
command -v mvn >/dev/null || fail "Maven not found. Install: brew install maven"
command -v docker >/dev/null || fail "Docker not found. Install Docker Desktop and start it"
docker info >/dev/null 2>&1 || fail "Docker is installed but not running. Start Docker Desktop"
echo "Java $JAVA_MAJOR, $(mvn -v | head -1), $(docker --version)"

APP_PID=""
cleanup() {
  [ -n "$APP_PID" ] && kill "$APP_PID" 2>/dev/null || true
  step "Stopping Postgres"
  docker compose down || true
}
trap cleanup EXIT

step "Starting Postgres (capped at 512 MB RAM, 1 CPU)"
docker compose up -d --wait
docker stats --no-stream --format 'Container {{.Name}}: {{.MemUsage}}' "$(docker compose ps -q postgres)"

step "Running tests (mvn verify, test JVM capped at 512 MB)"
mvn -B -q verify
echo "All tests passed"

step "Starting the app against local Postgres (heap capped at 512 MB)"
export APP_JWT_SECRET="${APP_JWT_SECRET:-local-dev-secret-$(date +%s)-0123456789abcdef}"
JAR=$(ls target/ct-*.jar | grep -v plain | head -1)
java -Xmx512m -XX:MaxMetaspaceSize=256m -jar "$JAR" > target/local-app.log 2>&1 &
APP_PID=$!

for _ in $(seq 1 60); do
  curl -fs localhost:8080/health >/dev/null 2>&1 && break
  kill -0 $APP_PID 2>/dev/null || { tail -30 target/local-app.log; fail "App stopped while starting (log above)"; }
  sleep 1
done
curl -fs localhost:8080/health || { tail -30 target/local-app.log; fail "App didn't answer /health in 60s"; }
echo
curl -fs -X POST localhost:8080/auth/otp/send -H 'Content-Type: application/json' \
  -d '{"phone":"9876543210"}' >/dev/null || fail "Send code call failed"
LOGIN=$(curl -fs -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
  -d '{"phone":"9876543210","otp":"123456","name":"Local check"}') || fail "Login call failed"
echo "$LOGIN" | grep -q '"token"' || fail "Login returned no token: $LOGIN"
echo "Login OK (all migrations ran on real Postgres)"

if command -v npm >/dev/null; then
  step "Frontend: install, lint, build"
  (cd ../frontend && npm ci --silent && npm run -s lint && npm run -s build) || fail "Frontend lint or build failed"
else
  echo "npm not found; skipping the frontend (install Node 22: brew install node@22)"
fi

step "Done"
echo "Tests passed, app runs on Postgres. Stopping everything now."
echo "App log: backend/target/local-app.log"
