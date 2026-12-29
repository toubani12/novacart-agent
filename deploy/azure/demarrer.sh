#!/usr/bin/env bash
# PostgreSQL écoute seulement en local et ne reçoit que son propre mot de passe.
env -i PATH="$PATH" LANG="$LANG" PGDATA="$PGDATA" POSTGRES_DB=novacart_v2 POSTGRES_USER=novacart \
  POSTGRES_PASSWORD="$DB_PASSWORD" POSTGRES_INITDB_ARGS=--auth-host=scram-sha-256 \
  docker-entrypoint.sh postgres -c listen_addresses=localhost &
gosu 10001 /opt/java/openjdk/bin/java -XX:MaxRAMPercentage=50 -jar /app/app.jar &
trap 'kill $(jobs -p); wait' TERM INT
# Si l'un des deux s'arrête, le conteneur s'arrête et Azure le relance.
wait -n
kill $(jobs -p) 2>/dev/null
wait
exit 1
