#!/bin/bash
# GAJOG TKD - Instala las tareas de crontab.txt en /etc/crontab (Linux o WSL).
# Uso:  sudo bash scripts/linux/instalar-cron.sh            (horario real)
#       sudo bash scripts/linux/instalar-cron.sh demo       (cada minuto, para la clase)
set -e
PROYECTO="$(cd "$(dirname "$0")/../.." && pwd)"
SCRIPT="$PROYECTO/scripts/linux/gajog-mantenimiento.bash"
chmod +x "$SCRIPT" "$PROYECTO/scripts/linux/"*.sh
sed -i '/# GAJOG-INICIO/,/# GAJOG-FIN/d' /etc/crontab
{
  echo "# GAJOG-INICIO"
  if [ "$1" = "demo" ]; then
    echo "* * * * *    root  $SCRIPT"
  else
    echo "30 21 * * *  root  $SCRIPT"
    echo "0  6  * * 1  root  $SCRIPT completo"
  fi
  echo "# GAJOG-FIN"
} >> /etc/crontab
service cron start 2>/dev/null || systemctl start cron 2>/dev/null || true
echo "Tareas instaladas en /etc/crontab:"
sed -n '/# GAJOG-INICIO/,/# GAJOG-FIN/p' /etc/crontab
