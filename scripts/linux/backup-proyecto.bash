#!/bin/bash
# =====================================================================
# GAJOG TKD - backup-proyecto.bash
# Backup de todo el sistema (código, configuración y documentación).
# /etc/crontab:   */5 * * * *  root  /opt/gajog/scripts/linux/backup-proyecto.bash
# =====================================================================
PROYECTO="$(cd "$(dirname "$0")/../.." && pwd)"
DESTINO="${GAJOG_RESPALDOS:-$PROYECTO/backups}/proyecto"
mkdir -p "$DESTINO"
tar -czf "$DESTINO/gajog_`date +%Y%m%d_%H%M%S`.tar.gz" \
  --exclude=build --exclude=.gradle --exclude=bin --exclude=logs --exclude=backups \
  --exclude=data --exclude=target --exclude=dist --exclude=application-local.properties --exclude=.vscode --exclude=.git --exclude=.env --exclude=.env.* --exclude=setenv.bat --exclude=setenv.sh \
  -C "$PROYECTO" .
# Conserva los últimos 24 (2 horas si corre cada 5 minutos)
ls -1t "$DESTINO"/gajog_*.tar.gz | tail -n +25 | xargs -r rm -f
exit 0
