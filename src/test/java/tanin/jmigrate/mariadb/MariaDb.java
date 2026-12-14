package tanin.jmigrate.mariadb;

class MariaDb {
  static String databaseUrl() {
    return System.getenv().getOrDefault("JMIGRATE_TEST_MARIADB_URL", "mariadb://jmigrate_test_user:test@127.0.0.1:3307/jmigrate_test");
  }
}
