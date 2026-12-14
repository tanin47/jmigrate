JMigrate: database schema change management for Java apps
==============================================================

[![Sonatype Central](https://maven-badges.sml.io/sonatype-central/io.github.tanin47/jmigrate/badge.png)](https://central.sonatype.com/artifact/io.github.tanin47/jmigrate)
[![Github Actions](https://github.com/tanin47/jmigrate/actions/workflows/ci.yml/badge.svg?branch=main)](https://github.com/tanin47/jmigrate/actions/workflows/ci.yml?query=branch%3Amain)
[![codecov](https://codecov.io/gh/tanin47/jmigrate/graph/badge.svg?token=SHP3UDYI7Z)](https://codecov.io/gh/tanin47/jmigrate)

JMigrate is a simple and reliable pure Java library for managing database schema changes.

It is excellent for desktop applications given the below characteristics:
- 📦 Zero external dependencies.
- 🔄 Support loading the database migration scripts from Java's resources with in a JAR file.
- 📝 Simple database migration scripts with numbering from 1.sql, 2.sql, and so on.
- 🔒 Support multi-instances with robust and reliable lock mechanism.
- ⚡ No separate CLI execution. You can run JMigrate when your application starts. It's simple to use.

We purposefully don't include JDBC drivers because you probably already include it in your project.
JMigrate loads an appropriate JDBC driver at runtime. It's simpler and avoid dependency conflict.

JMigrate is used by [Backdoor](https://github.com/tanin47/backdoor) and [JPing](https://github.com/tanin47/jping).

Try it out for your apps today! Please don't hesitate to open an issue if you have questions.

### Supported Databases

| Database      | Status         |
|---------------|----------------|
| PostgreSQL    | ✅ Supported    |
| SQLite        | ✅ Supported    |
| MySQL         | ✅ Supported (see [MySQL's limitation on DDL](#mysql-and-its-limitation-on-ddl)) |
| MariaDB       | ✅ Supported (see [MySQL's limitation on DDL](#mysql-and-its-limitation-on-ddl), which applies to MariaDB as well) |
| Oracle        | 🔜 Coming Soon |
| MS SQL Server | 🔜 Coming Soon |
| IBM DB2       | 🔜 Coming Soon |


Recommended Development Practice
---------------------------------

JMigrate is a painless and low-headache way of managing database schema changes. It enforces that your schema changes are tracked by git.

When an engineer gets a new version of the source code and runs the app, their database schemas are automatically updated.
In dev, we recommend setting `allowExecutingDownScripts` to false, so engineers aren't blocked when the down scripts (or revert scripts) need to be executed.

When the code is deployed to production, the database schemas are updated automatically. In prod, we strongly recommend
setting `allowExecutingDownScripts` to false in order to ensure there's no data loss. Once a migration script is deployed,
you should never modify it. If you need to make a schema change or revert the previous schema change, then you should
make a new migration script for that.


How to use it
---------------

First of all, please include JMigrate as your dependency:

```
<dependency>
    <groupId>io.github.tanin47</groupId>
    <artifactId>jmigrate</artifactId>
    <version>LATEST_VERSION_CHECK_MAVEN_CENTRAL</version>
</dependency>
```

You can check the latest version here: https://central.sonatype.com/artifact/io.github.tanin47/jmigrate

Then, you put your migration scripts under `./src/resources/migrations`. 
Your scripts should be numbered as follows: `1.sql`, `2.sql`, `3.sql`, and so on.

Each migration script consists of 2 sections: up and down. The structure should look like below:

```
# --- !Ups

CREATE TABLE "user"
(
    id TEXT PRIMARY KEY DEFAULT ('user-' || gen_random_uuid()),
    username TEXT NOT NULL UNIQUE,
    hashed_password TEXT NOT NULL,
    password_expired_at TIMESTAMP
);

# --- !Downs

DROP TABLE "user";
```

A migration script must not contain statements that return results, e.g. `SELECT`. JMigrate executes scripts with JDBC's
`Statement.executeUpdate`, which PostgreSQL, MySQL, and MariaDB reject for such statements. If you need to call a function for its side effect,
use a statement that returns no results instead:

| Database   | Instead of                  | Use                                                     |
|------------|-----------------------------|---------------------------------------------------------|
| PostgreSQL | `SELECT setval('seq', 10);` | `DO $$ BEGIN PERFORM setval('seq', 10); END $$;` or `ALTER SEQUENCE seq RESTART WITH 11;` |
| MySQL / MariaDB | `SELECT SLEEP(1);`     | `DO SLEEP(1);`                                          |

Then, when you app starts, you must call JMigrate to migrate your database:

```
import tanin.jmigrate.JMigrate;

JMigrate.migrate(
  "postgres://jmigrate_test_user:test@127.0.0.1:5432/jmigrate_test", // The target database URL. It can be a JDBC URL (e.g. jdbc:postgresql://..., jdbc:mysql://..., jdbc:mariadb://..., jdbc:sqlite:...) or postgres://user:pass@host:port/db, mysql://user:pass@host:port/db, or mariadb://user:pass@host:port/db
  YourApp.class, // The class that can access the resources. It should be a class that is in the same jar as the rsources that contain the migration scripts.
  "/migrations // The dir of the migration scripts within the resources,
  false // `allowExecutingDownScripts` indicates whether to allow the down script execution. Recommendation: false for production and true for development.
);
```

JMigrate will automatically migrate the database schema to the final state.

If `allowExecutingDownScripts` is false (recommended for production), and the down scripts need to be executed, an exception of `ExecutingDownScriptForbiddenException` will be thrown.

On MySQL, each migration script may contain only one statement by default. See [MySQL and its limitation on DDL](#mysql-and-its-limitation-on-ddl).

The database URL can be either a JDBC URL or a URL in the below format:

| Database   | URL                                                                                       |
|------------|-------------------------------------------------------------------------------------------|
| PostgreSQL | `postgres://user:pass@host:5432/db` or `jdbc:postgresql://host:5432/db?user=...&password=...` |
| MySQL      | `mysql://user:pass@host:3306/db` or `jdbc:mysql://host:3306/db?user=...&password=...`       |
| MariaDB    | `mariadb://user:pass@host:3306/db` or `jdbc:mariadb://host:3306/db?user=...&password=...`   |
| SQLite     | `jdbc:sqlite:/path/to/file.db`                                                            |

Remember to include the JDBC driver of your database (e.g. `org.postgresql:postgresql`, `com.mysql:mysql-connector-j`, `org.mariadb.jdbc:mariadb-java-client`, or `org.xerial:sqlite-jdbc`) in your project.


MySQL and its limitation on DDL
--------------------------------

MySQL is supported with a few differences from PostgreSQL and SQLite.
**Everything in this section applies to MariaDB as well**, including `allowMultipleStatementsOnMySQL`.
MariaDB works with both the MariaDB JDBC driver (`mariadb://` and `jdbc:mariadb://`) and the MySQL JDBC driver (`mysql://` and `jdbc:mysql://`).


- **Quote identifiers with backticks.** MySQL treats `"user"` as a string literal, not a table name. Use `` `user` `` or no quotes at all.
- **DDL statements cannot be rolled back.** On PostgreSQL and SQLite, DDL statements (e.g. `CREATE`, `ALTER`, `DROP`) are transactional,
  and JMigrate executes each migration script in a transaction, so a script that fails midway is rolled back entirely.
  On MySQL, every DDL statement commits implicitly, before and after it runs. A transaction cannot undo it.
- **Therefore, each migration script must contain only one statement by default.**

### One statement per script (default)

Since MySQL 8.0 and MariaDB 10.6, a single DDL statement is atomic: it either succeeds entirely or changes nothing. With one statement per script,
a failed script never leaves the database partially migrated. You can fix the script and run JMigrate again, just like on PostgreSQL.

JMigrate enforces this by disabling MySQL's `allowMultiQueries` (even if your JDBC URL enables it). A script with multiple statements
fails with a syntax error, and nothing in it is executed. For example, instead of one script that adds two columns, write two scripts:

```
# 4.sql
# --- !Ups

ALTER TABLE `user` ADD COLUMN `age` INT;

# --- !Downs

ALTER TABLE `user` DROP COLUMN `age`;
```

```
# 5.sql
# --- !Ups

ALTER TABLE `user` ADD COLUMN `nickname` TEXT;

# --- !Downs

ALTER TABLE `user` DROP COLUMN `nickname`;
```

Note that a single `ALTER TABLE` can contain multiple changes, e.g. ``ALTER TABLE `user` ADD COLUMN `age` INT, ADD COLUMN `nickname` TEXT;``,
and it is still one atomic statement.

### Multiple statements per script (opt-in)

If you need multiple statements in one script (e.g. adding a column and backfilling it with an `UPDATE`), you can opt in by setting `allowMultipleStatementsOnMySQL` to true:

```
JMigrate.migrate(
  "mysql://user:pass@127.0.0.1:3306/db",
  YourApp.class,
  "/migrations",
  false, // allowExecutingDownScripts
  true   // allowMultipleStatementsOnMySQL
);
```

The trade-off is that a script can now fail midway and leave the database *partially migrated*. Consider the below script:

```
# --- !Ups

ALTER TABLE `user` ADD COLUMN `age` INT;
ALTER TABLE `user` ADD COLUMN `nickname` NON_EXISTENT_TYPE;

# --- !Downs

ALTER TABLE `user` DROP COLUMN `nickname`;
ALTER TABLE `user` DROP COLUMN `age`;
```

The first statement succeeds and is committed. The second statement fails. `age` exists, but the script isn't recorded as applied.
Simply re-running the script would fail with "Duplicate column name 'age'".

JMigrate detects this situation instead of leaving you with a confusing error:

1. Before executing a script, JMigrate records it in the table `jmigrate_in_progress_script`.
2. The script and its bookkeeping (recording it as applied and removing it from `jmigrate_in_progress_script`) are executed together.
3. If the script fails, its record stays in `jmigrate_in_progress_script`, and JMigrate throws `PartiallyAppliedScriptException`.
4. JMigrate refuses to run any migration until the partially applied script is resolved. Every subsequent run throws `PartiallyAppliedScriptException` with instructions.

To resolve a partially applied script:

1. Inspect the database and manually revert the statements that were applied, so the database is in the state before the script was executed. In the above example, run ``ALTER TABLE `user` DROP COLUMN `age`;``.
2. Delete the row of the script from `jmigrate_in_progress_script`.
3. Fix the script and run JMigrate again.

Since JMigrate cannot tell which statements were applied, a script that fails on its very first statement (e.g. a syntax error) is also reported
as partially applied. In that case, there is nothing to revert, and you only need to delete the row from `jmigrate_in_progress_script`.

Data changes (`INSERT`, `UPDATE`, `DELETE`) are transactional on MySQL (with InnoDB), as long as no DDL statement is executed in between.

On PostgreSQL and SQLite, `allowMultipleStatementsOnMySQL` has no effect. They always allow multiple statements because a failed script is rolled back entirely.


How it works
-------------

JMigrate creates 2 database tables to manage the state of the database: `jmigrate_already_migrated_script` 
and `jmigrate_lock`. On MySQL, it creates an additional table, `jmigrate_in_progress_script`, to detect [partially applied scripts](#multiple-statements-per-script-opt-in).

Then, it checks the current set of scripts against the state in the database tables.

If the state is considered "dirty", then it will rollback to point where the state is clean and 
re-apply the later migration scripts. Then, the final state will be considered clean again.

For example, if you modify `5.sql`, it'll see that `5.sql` doesn't match what was previously 
applied as `5.sql`. It'll rollback until `4.sql` (exclusive) and apply the migration scripts from `5.sql`.

Generally, you should never modify prior migration scripts if they have been deployed to production where 
`allowExecutingDownScripts` is false. We emphasize again that `allowExecutingDownScripts` should be false in production.

If you accidentally modify a prior migration script, we recommend reverting the modification and re-deploy.

If you really want the modification, then you will need to modify the record in `jmigrate_already_migrated_script` to
match your modified script.

Each migration script and its record in `jmigrate_already_migrated_script` are executed in a single transaction.
On PostgreSQL and SQLite, a failed script is rolled back entirely. On MySQL, DDL statements cannot be rolled back;
see [MySQL and its limitation on DDL](#mysql-and-its-limitation-on-ddl).


How to develop
---------------

The tests run against PostgreSQL, MySQL, and MariaDB servers and a temporary SQLite file. The tests expect:

| Database   | Address          | User                          | Database        | Override with                |
|------------|------------------|-------------------------------|-----------------|------------------------------|
| PostgreSQL | `127.0.0.1:5432` | `jmigrate_test_user` / `test` | `jmigrate_test` | `JMIGRATE_TEST_POSTGRES_URL` |
| MySQL      | `127.0.0.1:3306` | `jmigrate_test_user` / `test` | `jmigrate_test` | `JMIGRATE_TEST_MYSQL_URL`    |
| MariaDB    | `127.0.0.1:3307` | `jmigrate_test_user` / `test` | `jmigrate_test` | `JMIGRATE_TEST_MARIADB_URL`  |

The MariaDB tests run all the MySQL tests twice: once with the MariaDB JDBC driver and once with the MySQL JDBC driver.

### Testing locally with Docker (recommended)

`./setup/start_databases.sh` starts PostgreSQL 16, MySQL 8.4, and MariaDB 11.4 with Docker Compose (see `setup/docker-compose.yml`).
These are the same images CI uses.

1. Start Docker.
2. Run `./setup/start_databases.sh`. It runs in the foreground and shows the databases' logs. Once all the databases are ready, it prints their URLs.
3. In another terminal, run `./gradlew test`.
4. When you're done, press Ctrl+C in the first terminal to stop the databases.

`./setup/start_databases.sh` removes the existing containers before starting, so every run gives you fresh databases.

If a database is already running on your machine (e.g. a local PostgreSQL on port 5432), the port is taken, and its container fails to start.
Either stop the local database (e.g. `brew services stop postgresql@16`), or map the container to another port and point the tests at it:

```
# In the first terminal:
POSTGRES_PORT=5433 ./setup/start_databases.sh

# In another terminal:
JMIGRATE_TEST_POSTGRES_URL=postgres://jmigrate_test_user:test@127.0.0.1:5433/jmigrate_test ./gradlew test
```

The ports can be overridden with `POSTGRES_PORT`, `MYSQL_PORT`, and `MARIADB_PORT`.

### Testing locally without Docker

1. PostgreSQL: run `./setup/setup_db.sh`.
2. MySQL: run `mysql -u root < ./setup/mysql.sql`.
3. MariaDB: run `mariadb -u root < ./setup/mysql.sql` on a MariaDB server listening on port 3307.
4. Run `./gradlew test`.


How to publish the JAR file
----------------------------

This flow has been set up as the Github Actions workflow: `publish-jar`.

1. Set up `~/.jreleaser/config.toml` with `JRELEASER_MAVENCENTRAL_USERNAME` and `JRELEASER_MAVENCENTRAL_PASSWORD`
2. Run `./gradlew clean publish jreleaseDeploy`. It is *IMPORTANT* to include *clean*.


How to release a new version
-----------------------------

1. Set a new version in `build.gradle.kts` and merge.
2. Create a new release and a new tag. The tag format should be `X.Y.Z` e.g. `1.1.4`.
