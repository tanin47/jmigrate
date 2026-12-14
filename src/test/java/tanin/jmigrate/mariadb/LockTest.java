package tanin.jmigrate.mariadb;

/**
 * Runs all the MySQL tests against MariaDB with the MariaDB JDBC driver.
 */
public class LockTest extends tanin.jmigrate.mysql.LockTest {
  @Override
  protected String databaseUrl() {
    return MariaDb.databaseUrl();
  }
}
