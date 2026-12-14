package tanin.jmigrate.mariadb;

/**
 * Runs all the MySQL tests against MariaDB with the MariaDB JDBC driver.
 */
public class MigrateTest extends tanin.jmigrate.mysql.MigrateTest {
  @Override
  protected String databaseUrl() {
    return MariaDb.databaseUrl();
  }
}
