#!/usr/bin/env bash
# Contrôle HTTP Actuator sans installer curl dans l'image Java.
set -euo pipefail
exec 3<>/dev/tcp/127.0.0.1/"${SERVER_PORT:-8080}"
printf 'GET /actuator/health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' >&3
IFS= read -r status <&3
[[ "$status" == 'HTTP/1.1 200'* ]]
