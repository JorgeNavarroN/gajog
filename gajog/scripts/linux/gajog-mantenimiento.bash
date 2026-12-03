#!/bin/bash
# =====================================================================
# GAJOG TKD - Script de mantenimiento programado con cron
#
# Se programa en /etc/crontab (ver scripts/linux/crontab.txt):
#   30 21 * * *  root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash
#   0  6  * * 1  root  /opt/gajog/scripts/linux/gajog-mantenimiento.bash completo
#
# Qué hace:
#   1. Respalda la base de datos (mysqldump, o copia del archivo H2 en modo demo)
#   2. Comprime el respaldo y calcula su huella SHA-256
#   3. Borra respaldos con más de DIAS_RETENCION días
#   4. Comprime los logs viejos (solo en modo "completo", los lunes)
#   5. Verifica que el sistema responda (/actuator/health)
#   6. Deja todo registrado en logs/mantenimiento.log
# =====================================================================

PROYECTO="$(cd "$(dirname "$0")/../.." && pwd)"
RESPALDOS="${GAJOG_RESPALDOS:-$PROYECTO/backups}"
LOGS="${GAJOG_LOGS:-$PROYECTO/logs}"
DIAS_RETENCION="${DIAS_RETENCION:-7}"
URL_APP="${URL_APP:-http://localhost:8080}"
MODO="${1:-diario}"
FECHA=$(date +%Y%m%d_%H%M%S)
mkdir -p "$RESPALDOS" "$LOGS"
LOG="$LOGS/mantenimiento.log"

log() {
  echo "$(date '+%Y-%m-%d %H:%M:%S.000') | $(printf '%-5s' "$1") | cron | ${USER:-root} | $2" | tee -a "$LOG"
}

leer_propiedad() {  # leer_propiedad clave  -> valor desde application-local.properties
  local archivo="$PROYECTO/src/main/resources/application-local.properties"
  [ -f "$archivo" ] && grep -E "^$1=" "$archivo" | head -n1 | cut -d= -f2- | tr -d '\r'
}

log INFO "MANTENIMIENTO iniciado modo=$MODO"

# ---------------------------------------------------------------- 1 y 2. Respaldo
URL_BD="${DB_URL:-$(leer_propiedad spring.datasource.url)}"
USUARIO_BD="${DB_USERNAME:-$(leer_propiedad spring.datasource.username)}"
CLAVE_BD="${DB_PASSWORD:-$(leer_propiedad spring.datasource.password)}"
ARCHIVO=""

if [ -z "$URL_BD" ] && [ -f "$PROYECTO/data/gajog-demo.mv.db" ]; then
  URL_BD="jdbc:h2:file:./data/gajog-demo"
fi

case "$URL_BD" in
  jdbc:h2:*)
    ARCHIVO="$RESPALDOS/cron_${FECHA}_h2.tar.gz"
    tar -czf "$ARCHIVO" -C "$PROYECTO" data && log INFO "RESPALDO base demo H2 copiada"
    ;;
  jdbc:mysql:*)
    SERVIDOR=$(echo "$URL_BD" | sed -E 's#jdbc:mysql://([^:/]+).*#\1#')
    PUERTO=$(echo "$URL_BD" | sed -nE 's#jdbc:mysql://[^:/]+:([0-9]+).*#\1#p'); PUERTO=${PUERTO:-3306}
    BASE=$(echo "$URL_BD" | sed -E 's#jdbc:mysql://[^/]+/([^?]+).*#\1#')
    EXTRA=""; case "$SERVIDOR" in *tidbcloud.com) EXTRA="--ssl-mode=REQUIRED --column-statistics=0 --set-gtid-purged=OFF";; esac
    ARCHIVO="$RESPALDOS/cron_${FECHA}_${BASE}.sql.gz"
    if command -v mysqldump >/dev/null 2>&1; then
      MYSQL_PWD="$CLAVE_BD" mysqldump --host="$SERVIDOR" --port="$PUERTO" --user="$USUARIO_BD" \
        --single-transaction --no-tablespaces $EXTRA "$BASE" 2>>"$LOG" | gzip > "$ARCHIVO"
      [ "${PIPESTATUS[0]}" -eq 0 ] || { rm -f "$ARCHIVO"; ARCHIVO=""; }
    else
      log WARN "RESPALDO mysqldump no está instalado; se usa el respaldo automático de la aplicación"
      ARCHIVO=""
    fi
    ;;
  *)
    log WARN "RESPALDO no se encontró la configuración de la base de datos"
    ;;
esac

if [ -n "$ARCHIVO" ] && [ -s "$ARCHIVO" ]; then
  TAMANO=$(du -h "$ARCHIVO" | cut -f1)
  HUELLA=$(sha256sum "$ARCHIVO" | cut -c1-16)
  log INFO "RESPALDO_OK archivo=$(basename "$ARCHIVO") tamano=$TAMANO sha256=$HUELLA"
else
  log ERROR "RESPALDO_FALLIDO revisa la conexión a la base de datos"
fi

# ---------------------------------------------------------------- 3. Retención
BORRADOS=$(find "$RESPALDOS" -name 'cron_*' -type f -mtime +"$DIAS_RETENCION" -print -delete | wc -l)
log INFO "RETENCION respaldos borrados=$BORRADOS (más de $DIAS_RETENCION días)"

# ---------------------------------------------------------------- 4. Logs (solo lunes / modo completo)
if [ "$MODO" = "completo" ]; then
  COMPRIMIDOS=0
  for f in $(find "$LOGS" -maxdepth 1 -name '*.log' -type f -mtime +7 ! -name 'mantenimiento.log'); do
    gzip -f "$f" && COMPRIMIDOS=$((COMPRIMIDOS + 1))
  done
  ESPACIO=$(du -sh "$PROYECTO" 2>/dev/null | cut -f1)
  log INFO "LOGS comprimidos=$COMPRIMIDOS espacio_proyecto=$ESPACIO"
fi

# ---------------------------------------------------------------- 5. Salud
if command -v curl >/dev/null 2>&1; then
  if curl -fsS --max-time 10 "$URL_APP/actuator/health" 2>/dev/null | grep -q '"status":"UP"'; then
    log INFO "SALUD OK url=$URL_APP"
  else
    log WARN "SALUD el sistema no responde en $URL_APP (puede estar apagado)"
  fi
fi

log INFO "MANTENIMIENTO terminado modo=$MODO"
exit 0
