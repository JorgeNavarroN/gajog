#!/bin/bash
# =====================================================================
# GAJOG TKD - Respaldo de la base de datos para un servidor Linux.
# Variables de entorno necesarias: DB_HOST DB_PORT DB_NAME DB_USER DB_PASSWORD
# Uso manual:  ./respaldo-bd.sh        Uso automático: ver crontab.txt
# =====================================================================
set -euo pipefail
CARPETA="${GAJOG_RESPALDOS:-/opt/gajog/backups}"
LOG="${GAJOG_LOGS:-/opt/gajog/logs}/mantenimiento.log"
DIAS="${DIAS_RETENCION:-7}"
mkdir -p "$CARPETA" "$(dirname "$LOG")"
log() { echo "$(date '+%Y-%m-%d %H:%M:%S.000') | $1 | script | cron | $2" | tee -a "$LOG"; }

ARCHIVO="$CARPETA/manual_$(date +%Y%m%d_%H%M%S).sql.gz"
log INFO "RESPALDO iniciado base=$DB_NAME servidor=$DB_HOST"
if MYSQL_PWD="$DB_PASSWORD" mysqldump --host="$DB_HOST" --port="${DB_PORT:-3306}" --user="$DB_USER" \
      --single-transaction --no-tablespaces --column-statistics=0 --set-gtid-purged=OFF \
      --ssl-mode=REQUIRED --default-character-set=utf8mb4 "$DB_NAME" | gzip > "$ARCHIVO"; then
  log INFO "RESPALDO_OK archivo=$(basename "$ARCHIVO") tamano=$(du -h "$ARCHIVO" | cut -f1) sha256=$(sha256sum "$ARCHIVO" | cut -c1-16)"
else
  rm -f "$ARCHIVO"
  log ERROR "RESPALDO_FALLIDO revisa la conexión a la base de datos"
  exit 1
fi
BORRADOS=$(find "$CARPETA" -name 'manual_*.sql.gz' -mtime +"$DIAS" -print -delete | wc -l)
[ "$BORRADOS" -gt 0 ] && log INFO "RESPALDO retencion: se borraron $BORRADOS respaldos"
exit 0
