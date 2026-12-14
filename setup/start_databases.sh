#!/usr/bin/env bash
# Starts PostgreSQL, MySQL, and MariaDB for JMigrate's tests with Docker Compose, and waits until they are ready.
# Running it again recreates the containers, which gives you fresh databases.
#
# Usage: ./setup/start_databases.sh
#
# The host ports can be overridden with POSTGRES_PORT, MYSQL_PORT, and MARIADB_PORT, e.g.
#   POSTGRES_PORT=5433 ./setup/start_databases.sh
# If you override a port, point the tests at it with the corresponding environment variable, e.g.
#   JMIGRATE_TEST_POSTGRES_URL=postgres://jmigrate_test_user:test@127.0.0.1:5433/jmigrate_test ./gradlew test
set -euo pipefail

DIR="$( cd "$( dirname "${BASH_SOURCE[0]}" )" && pwd )"
COMPOSE_FILE="$DIR/docker-compose.yml"
POSTGRES_PORT="${POSTGRES_PORT:-5432}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MARIADB_PORT="${MARIADB_PORT:-3307}"
export POSTGRES_PORT MYSQL_PORT MARIADB_PORT

echo "Starting the databases..."
docker compose -f "$COMPOSE_FILE" up -d --force-recreate --wait

echo "All databases are ready:"
echo "  PostgreSQL: postgres://jmigrate_test_user:test@127.0.0.1:$POSTGRES_PORT/jmigrate_test"
echo "  MySQL:      mysql://jmigrate_test_user:test@127.0.0.1:$MYSQL_PORT/jmigrate_test"
echo "  MariaDB:    mariadb://jmigrate_test_user:test@127.0.0.1:$MARIADB_PORT/jmigrate_test"
echo "Stop them with: docker compose -f $COMPOSE_FILE down"
