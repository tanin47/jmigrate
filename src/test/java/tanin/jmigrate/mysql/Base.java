package tanin.jmigrate.mysql;

import org.junit.jupiter.api.BeforeEach;
import tanin.jmigrate.DatabaseConnection;

public class Base extends tanin.jmigrate.Base {
  static String DATABASE_URL = "mysql://jmigrate_test_user:test@127.0.0.1:3306/jmigrate_test";

  void resetDatabase() throws Exception {
    try (var conn = new DatabaseConnection(DATABASE_URL)) {
      conn.execute("DROP DATABASE IF EXISTS jmigrate_test");
      conn.execute("CREATE DATABASE jmigrate_test");
    }
  }

  boolean tableExists(DatabaseConnection conn, String table) throws Exception {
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
  void setUp() throws Exception {
    resetDatabase();
  }
}
