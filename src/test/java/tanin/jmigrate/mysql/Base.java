package tanin.jmigrate.mysql;

import org.junit.jupiter.api.BeforeEach;
import tanin.jmigrate.DatabaseConnection;

import java.net.URI;

/**
 * The base for MySQL tests. MariaDB tests reuse all the MySQL tests by overriding {@link #databaseUrl()}.
 */
public class Base extends tanin.jmigrate.Base {
  protected final String DATABASE_URL = databaseUrl();

  protected String databaseUrl() {
    return System.getenv().getOrDefault("JMIGRATE_TEST_MYSQL_URL", "mysql://jmigrate_test_user:test@127.0.0.1:3306/jmigrate_test");
  }

  /**
   * Converts DATABASE_URL (e.g. mysql://user:pass@host:port/db) into a JDBC URL with the given query string.
   */
  protected String jdbcUrl(String query) throws Exception {
    var uri = new URI(DATABASE_URL);
    var userAndPassword = uri.getUserInfo().split(":", 2);
    return "jdbc:" + uri.getScheme() + "://" + uri.getHost() + ":" + uri.getPort() + uri.getPath() +
      "?user=" + userAndPassword[0] + "&password=" + userAndPassword[1] + "&" + query;
  }

  void resetDatabase() throws Exception {
    try (var conn = new DatabaseConnection(DATABASE_URL)) {
      conn.execute("DROP DATABASE IF EXISTS jmigrate_test");
      conn.execute("CREATE DATABASE jmigrate_test");
    }
  }

  protected boolean tableExists(DatabaseConnection conn, String table) throws Exception {
    var exists = new boolean[]{false};
    conn.executeQuery(
      "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = '" + table + "'",
      rs -> {
        rs.next();
        exists[0] = rs.getInt(1) > 0;
      }
    );
    return exists[0];
  }

  @BeforeEach
  public void setUp() throws Exception {
    resetDatabase();
  }
}
