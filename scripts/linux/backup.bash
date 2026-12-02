#!/bin/bash
# =====================================================================
# GAJOG TKD - backup.bash  (igual al ejemplo de clase)
# Backup de la base MySQL comprimido con gzip.
#
# Programarlo en /etc/crontab:
#   30 21 * * *   root  /opt/gajog/scripts/linux/backup.bash     # todas las noches 9:30 p.m.
#   */5 * * * *   root  /opt/gajog/scripts/linux/backup.bash     # cada 5 minutos
# =====================================================================
USUARIO="${DB_USERNAME:-root}"
CLAVE="${DB_PASSWORD:-}"
BASE="${DB_NAME:-taekwondo_db}"
DESTINO="${GAJOG_RESPALDOS:-/opt/gajog/backups}/bd"
mkdir -p "$DESTINO"
cd "$DESTINO" || exit 1

mysqldump --opt --events --routines --triggers --default-character-set=utf8 \
  -u "$USUARIO" --password="$CLAVE" "$BASE" | gzip -c > bd_${BASE}_`date +%Y%m%d_%H%M%S`.sql.gz

# Conserva solo los respaldos de los últimos 7 días
find "$DESTINO" -name 'bd_*.sql.gz' -mtime +7 -delete
exit 0
