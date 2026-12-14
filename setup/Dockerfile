# A single image that runs all the databases needed by JMigrate's tests.
# SQLite needs no server, so it isn't included.
#
#   PostgreSQL 16: port 5432, user jmigrate_test_user / test, database jmigrate_test
#   MySQL 8.0:     port 3306, user jmigrate_test_user / test, database jmigrate_test
#
# Use ./setup/start_databases.sh to build and run it.
FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update \
  && apt-get install -y --no-install-recommends postgresql mysql-server \
  && rm -rf /var/lib/apt/lists/*

# PostgreSQL: listen on all interfaces and allow password auth from anywhere.
RUN PG_CONF="/etc/postgresql/$(ls /usr/lib/postgresql)/main" \
  && echo "listen_addresses = '*'" >> "$PG_CONF/postgresql.conf" \
  && echo "host all all 0.0.0.0/0 scram-sha-256" >> "$PG_CONF/pg_hba.conf" \
  && echo "host all all ::/0 scram-sha-256" >> "$PG_CONF/pg_hba.conf"

# MySQL: listen on all interfaces.
RUN printf '[mysqld]\nbind-address = 0.0.0.0\nmysqlx = OFF\n' > /etc/mysql/mysql.conf.d/zz-jmigrate.cnf

# Create the test users and databases at build time, so the container starts quickly.
COPY db.sql mysql.sql /tmp/
RUN pg_ctlcluster "$(ls /usr/lib/postgresql)" main start \
  && su postgres -c "psql -v ON_ERROR_STOP=1 -d postgres -f /tmp/db.sql" \
  && pg_ctlcluster "$(ls /usr/lib/postgresql)" main stop \
  && service mysql start \
  && mysql -u root < /tmp/mysql.sql \
  && service mysql stop

COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN chmod +x /usr/local/bin/docker-entrypoint.sh

EXPOSE 5432 3306

ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
