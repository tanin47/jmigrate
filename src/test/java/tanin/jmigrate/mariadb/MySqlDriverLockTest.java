package tanin.jmigrate.mariadb;

/**
 * Runs all the MySQL tests against MariaDB with the MySQL JDBC driver.
 */
public class MySqlDriverLockTest extends tanin.jmigrate.mysql.LockTest {
  @Override
  protected String databaseUrl() {
    return MariaDb.databaseUrl().replaceFirst("^mariadb://", "mysql://");
  }
}
