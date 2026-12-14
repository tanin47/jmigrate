#!/usr/bin/env bash
# Starts PostgreSQL and MySQL inside the container and keeps running until the container is stopped.
set -euo pipefail

PG_VERSION="$(ls /usr/lib/postgresql)"

stop_all() {
  echo "Stopping databases..."
  service mysql stop || true
  pg_ctlcluster "$PG_VERSION" main stop || true
  exit 0
}
trap stop_all TERM INT

pg_ctlcluster "$PG_VERSION" main start
service mysql start

echo "PostgreSQL $PG_VERSION is listening on 5432."
echo "MySQL $(mysqld --version | awk '{print $3}') is listening on 3306."
echo "All databases are ready."

# Wait in the background, so the trap can run when the container is stopped.
sleep infinity &
wait $!
