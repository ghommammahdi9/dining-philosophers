#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
for port in 8200 8201 8202; do curl -sf --max-time 2 -X POST "http://localhost:$port/api/stop" >/dev/null || true; done
for name in philosopher-0 philosopher-1 philosopher-2 monitor supervisor; do
  file=".run/$name.pid"
  [ -f "$file" ] || continue
  pid="$(cat "$file")"
  case "$pid" in ''|*[!0-9]*) echo "PID invalide dans $file" >&2; continue;; esac
  # Éviter de terminer un processus sans rapport si le PID a été réutilisé.
  if [ "$(readlink -f "/proc/$pid/cwd" 2>/dev/null || true)" = "$PWD" ] && [ -r "/proc/$pid/cmdline" ] && tr '\0' ' ' < "/proc/$pid/cmdline" | rg -q '(philosopher|monitor|supervisor)-service/target/'; then
    kill "$pid" 2>/dev/null || true
    for attempt in {1..100}; do
      kill -0 "$pid" 2>/dev/null || break
      sleep .1
    done
    if kill -0 "$pid" 2>/dev/null; then
      echo "Processus $pid toujours actif : arrêt forcé du service du projet." >&2
      kill -KILL "$pid" 2>/dev/null || true
    fi
  fi
  mv "$file" "$file.stopped"
done
if [ -f .run/cohort ]; then mv .run/cohort .run/previous-cohort; fi
printf 'Arrêt demandé à toute la cohorte ; journaux conservés dans .run/.\n'
