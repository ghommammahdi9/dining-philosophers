#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mode="${1:-spoiled}"
case "$mode" in spoiled|naive|unsafe|locked|token|zookeeper) ;; *) echo 'Mode invalide' >&2; exit 2;; esac
if [ -e .run/cohort ]; then echo 'Une cohorte existe. Arrêter avec scripts/stop-local.sh avant de recommencer.' >&2; exit 1; fi
python3 - <<'CHECK_PORTS'
import socket
for port in [8180,8181,8200,8201,8202]:
    with socket.socket() as sock:
        sock.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1)
        try: sock.bind(('127.0.0.1',port))
        except OSError: raise SystemExit(f'Port {port} occupé ; arrêter la cohorte existante avant de lancer.')
CHECK_PORTS
mkdir -p .run
# Pas de reprise d'une JVM isolée : nouvelle époque pour toute la cohorte.
epoch="$(cat /proc/sys/kernel/random/uuid)"
printf '%s\n' "$epoch" > .run/cohort
mvn -B package -DskipTests > .run/build.log 2>&1 || { mv .run/cohort .run/failed-cohort; echo 'Compilation échouée : .run/build.log' >&2; exit 1; }
peers='http://localhost:8200,http://localhost:8201,http://localhost:8202'
started=()
cleanup_failed() {
  for pid in "${started[@]}"; do kill "$pid" 2>/dev/null || true; done
  mv .run/cohort .run/failed-cohort 2>/dev/null || true
}
trap cleanup_failed ERR
launch() {
  local name="$1" module="$2"; shift 2
  java -jar "$module/target/$module-1.0.0.jar" "$@" > ".run/$name.log" 2>&1 &
  local pid=$!; started+=("$pid"); printf '%s\n' "$pid" > ".run/$name.pid"
}
launch supervisor supervisor-service --server.port=8180 --app.count=3
launch monitor monitor-service --server.port=8181 "--app.peers=$peers" --app.kafka-enabled=false
for id in 0 1 2; do
  launch "philosopher-$id" philosopher-service "--server.port=$((8200+id))" "--app.id=$id" "--app.peers=$peers" "--app.mode=$mode" "--app.epoch=$epoch" --app.kafka-enabled=false
 done
python3 - <<'PY'
import time,urllib.request
for port in [8180,8181,8200,8201,8202]:
    deadline=time.monotonic()+80
    while True:
        try:
            with urllib.request.urlopen(f'http://localhost:{port}/actuator/health',timeout=1) as r:
                if r.status==200:break
        except Exception:
            if time.monotonic()>deadline:raise SystemExit(f'Service {port} non prêt : voir .run/*.log')
            time.sleep(.5)
PY
trap - ERR
printf 'Cohorte %s prête. Tableau de bord : http://localhost:8181\n' "$epoch"
printf 'Démarrer : curl -X POST "http://localhost:8181/api/cohort/start?mode=%s"\n' "$mode"
