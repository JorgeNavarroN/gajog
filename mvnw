#!/bin/sh
# ----------------------------------------------------------------------------
# GAJOG TKD - Maven Wrapper para Linux/macOS/Git Bash
# Descarga Maven la primera vez y luego lo ejecuta. Uso: ./mvnw clean package
# ----------------------------------------------------------------------------
set -e
PROYECTO=$(cd "$(dirname "$0")" && pwd)
URL="https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip"
if [ -f "$PROYECTO/.mvn/wrapper/maven-wrapper.properties" ]; then
  URL=$(sed -n 's/^distributionUrl=//p' "$PROYECTO/.mvn/wrapper/maven-wrapper.properties" | tr -d '\r')
fi
NOMBRE=$(basename "$URL" .zip)
DESTINO="$HOME/.m2/wrapper/dists/$NOMBRE"
if [ ! -f "$DESTINO/listo.txt" ]; then
  echo "Descargando $URL"
  mkdir -p "$DESTINO"
  curl -fsSL "$URL" -o "$DESTINO/maven.zip"
  (cd "$DESTINO" && unzip -q -o maven.zip && rm maven.zip)
  echo ok > "$DESTINO/listo.txt"
fi
MVN=$(find "$DESTINO" -path '*/bin/mvn' -type f | head -n 1)
exec "$MVN" -f "$PROYECTO/pom.xml" "$@"
