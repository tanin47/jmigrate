#!/usr/bin/env bash
# Builds the test database image and (re)starts it as a container.
#
# Usage: ./setup/start_databases.sh
#
# The host ports can be overridden with POSTGRES_PORT and MYSQL_PORT, e.g.
#   POSTGRES_PORT=5433 ./setup/start_databases.sh
# Note that the tests expect PostgreSQL on 5432 and MySQL on 3306.
set -euo pipefail

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
IMAGE="jmigrate-test-databases"
CONTAINER="jmigrate-test-databases"
POSTGRES_PORT="${POSTGRES_PORT:-5432}"
MYSQL_PORT="${MYSQL_PORT:-3306}"

echo "Building the image $IMAGE..."
docker build -t "$IMAGE" "$DIR"

if docker ps -a --format '{{.Names}}' | grep -qx "$CONTAINER"; then
  echo "Removing the existing container $CONTAINER..."
  docker rm -f "$CONTAINER" > /dev/null
fi

echo "Starting the container $CONTAINER..."
docker run -d \
  --name "$CONTAINER" \
  -p "$POSTGRES_PORT:5432" \
  -p "$MYSQL_PORT:3306" \
  "$IMAGE" > /dev/null

echo "Waiting for the databases to be ready..."
for _ in $(seq 1 60); do
  if docker exec "$CONTAINER" pg_isready -h 127.0.0.1 -q \
    && docker exec "$CONTAINER" mysqladmin ping -h 127.0.0.1 --silent > /dev/null 2>&1; then
    echo "All databases are ready:"
    echo "  PostgreSQL: postgres://jmigrate_test_user:test@127.0.0.1:$POSTGRES_PORT/jmigrate_test"
    echo "  MySQL:      mysql://jmigrate_test_user:test@127.0.0.1:$MYSQL_PORT/jmigrate_test"
    echo "Stop them with: docker rm -f $CONTAINER"
    exit 0
  fi
  sleep 1
done

echo "The databases didn't become ready in 60 seconds. Logs:" >&2
docker logs "$CONTAINER" >&2
exit 1
