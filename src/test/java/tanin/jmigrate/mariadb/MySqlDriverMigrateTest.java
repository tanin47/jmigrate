package tanin.jmigrate.mariadb;

/**
 * Runs all the MySQL tests against MariaDB with the MySQL JDBC driver.
 */
public class MySqlDriverMigrateTest extends tanin.jmigrate.mysql.MigrateTest {
  @Override
  protected String databaseUrl() {
    return MariaDb.databaseUrl().replaceFirst("^mariadb://", "mysql://");
  }
}
