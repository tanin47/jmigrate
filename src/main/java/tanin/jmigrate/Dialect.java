package tanin.jmigrate;

/**
 * Database-specific differences that JMigrate needs to care about.
 */
public enum Dialect {
  POSTGRES("TEXT", "TIMESTAMP", true),
  SQLITE("TEXT", "TIMESTAMP", true),
  // MySQL's TIMESTAMP ends in 2038 and is time-zone converted; DATETIME has neither problem.
  // MySQL's TEXT is limited to 64KB; LONGTEXT is used for the migration scripts.
  MYSQL("LONGTEXT", "DATETIME(3)", false);

  public final String textType;
  public final String timestampType;
  /**
   * Whether DDL statements (CREATE, ALTER, DROP, etc.) can be rolled back. MySQL and MariaDB commit implicitly
   * before and after every DDL statement, so a failed migration script may leave the database partially migrated.
   */
  public final boolean supportsTransactionalDdl;

  Dialect(String textType, String timestampType, boolean supportsTransactionalDdl) {
    this.textType = textType;
    this.timestampType = timestampType;
    this.supportsTransactionalDdl = supportsTransactionalDdl;
  }

  public static Dialect fromProductName(String productName) {
    var name = productName.toLowerCase();
    if (name.contains("postgres")) {
      return POSTGRES;
    } else if (name.contains("sqlite")) {
      return SQLITE;
    } else if (name.contains("mysql") || name.contains("mariadb")) {
      return MYSQL;
    } else {
      throw new IllegalArgumentException("JMigrate doesn't support the database: " + productName);
    }
  }
}
