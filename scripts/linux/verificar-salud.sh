#!/bin/bash
# GAJOG TKD - Verifica /actuator/health (monitoreo externo para cron)
URL="${1:-http://localhost:8080/gajog}"
LOG="${GAJOG_LOGS:-/opt/gajog/logs}/mantenimiento.log"
mkdir -p "$(dirname "$LOG")"
log() { echo "$(date '+%Y-%m-%d %H:%M:%S.000') | $1 | script | cron | $2" | tee -a "$LOG"; }
if RESPUESTA=$(curl -fsS --max-time 10 "$URL/actuator/health") && echo "$RESPUESTA" | grep -q '"status":"UP"'; then
  log INFO "SALUD_EXTERNA OK url=$URL"
else
  log ERROR "SALUD_EXTERNA SIN_RESPUESTA url=$URL"
  exit 1
fi
