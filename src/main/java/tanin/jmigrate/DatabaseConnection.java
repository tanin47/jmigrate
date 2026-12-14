package tanin.jmigrate;

import java.net.URI;
import java.net.URISyntaxException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Properties;
import java.util.logging.Logger;

public class DatabaseConnection implements AutoCloseable {
  private static final Logger logger = Logger.getLogger(DatabaseConnection.class.getName());
  public Connection connection;
  /**
   * Whether a migration script may contain multiple statements. This only affects MySQL and MariaDB.
   * PostgreSQL and SQLite always run a whole script in a transaction, so multiple statements are safe there.
   */
  public final boolean allowMultipleStatementsOnMySQL;

  public DatabaseConnection(String url) throws SQLException, URISyntaxException {
    this(url, false);
  }

  public DatabaseConnection(String url, boolean allowMultipleStatementsOnMySQL) throws SQLException, URISyntaxException {
    this.allowMultipleStatementsOnMySQL = allowMultipleStatementsOnMySQL;
    var props = new Properties();

    if (url.startsWith("postgresql://") || url.startsWith("postgres://")) {
      url = convertToJdbcUrl(url, "jdbc:postgresql://", props);
    } else if (url.startsWith("mysql://")) {
      url = convertToJdbcUrl(url, "jdbc:mysql://", props);
    } else if (url.startsWith("mariadb://")) {
      url = convertToJdbcUrl(url, "jdbc:mariadb://", props);
    }

    if (url.startsWith("jdbc:mysql:") || url.startsWith("jdbc:mariadb:")) {
      // MySQL and MariaDB cannot roll back DDL statements, so a script with multiple statements might be partially applied.
      // By default, only one statement per script is allowed.
      // allowMultiQueries is removed from the URL because the MariaDB driver lets the URL override the properties.
      url = removeQueryParameter(url, "allowMultiQueries");
      props.setProperty("allowMultiQueries", String.valueOf(allowMultipleStatementsOnMySQL));
    }

    connection = DriverManager.getConnection(url, props);
  }

  static String removeQueryParameter(String url, String name) {
    var queryIndex = url.indexOf('?');
    if (queryIndex == -1) {
      return url;
    }

    var params = new ArrayList<String>();
    for (var param : url.substring(queryIndex + 1).split("&")) {
      var key = param.split("=", 2)[0];
      if (!param.isEmpty() && !key.equalsIgnoreCase(name)) {
        params.add(param);
      }
    }

    var base = url.substring(0, queryIndex);
    return params.isEmpty() ? base : base + "?" + String.join("&", params);
  }

  private static String convertToJdbcUrl(String url, String jdbcPrefix, Properties props) throws URISyntaxException {
    var uri = new URI(url);
    var host = uri.getHost();
    var port = uri.getPort();
    var database = uri.getPath().substring(1);
    var portStr = port == -1 ? "" : ":" + port;

    var userInfo = uri.getUserInfo();

    if (userInfo != null) {
      var userAndPassword = userInfo.split(":", 2);

      if (userAndPassword.length == 2) {
        props.setProperty("user", userAndPassword[0]);
        props.setProperty("password", userAndPassword[1]);
      }
    }

    return jdbcPrefix + host + portStr + "/" + database;
  }

  DatabaseConnection(Connection connection, boolean allowMultipleStatementsOnMySQL) {
    this.connection = connection;
    this.allowMultipleStatementsOnMySQL = allowMultipleStatementsOnMySQL;
  }

  private Dialect dialect;

  public Dialect getDialect() throws SQLException {
    if (dialect == null) {
      dialect = Dialect.fromProductName(connection.getMetaData().getDatabaseProductName());
    }
    return dialect;
  }

  public interface Transaction {
    void run() throws SQLException;
  }

  /**
   * Runs the given block in a transaction. The transaction is rolled back if the block throws.
   * Note that, on MySQL and MariaDB, DDL statements commit implicitly and cannot be rolled back.
   */
  public void inTransaction(Transaction transaction) throws SQLException {
    connection.setAutoCommit(false);
    try {
      transaction.run();
      connection.commit();
    } catch (Exception e) {
      try {
        connection.rollback();
      } catch (SQLException rollbackException) {
        e.addSuppressed(rollbackException);
      }
      throw e;
    } finally {
      connection.setAutoCommit(true);
    }
  }

  /**
   * Executes a migration script, which might contain multiple statements.
   * <p>
   * Statement.executeUpdate is used for all databases because it executes all the statements on every database.
   * SQLite's PreparedStatement and Statement.execute only execute the first statement and silently ignore the rest.
   * A migration script must not contain statements that return results (e.g. SELECT); PostgreSQL and MySQL reject them
   * with executeUpdate.
   */
  public void executeScript(String script) throws SQLException {
    logger.info("Executing: " + script);
    try (var stmt = connection.createStatement()) {
      stmt.executeUpdate(script);
    }
  }

  public void execute(String sql) throws SQLException {
    execute(sql, new Object[0]);
  }

  public void execute(String sql, Object[] args) throws SQLException {
    logger.info("Executing: " + sql);
    try (var stmt = connection.prepareStatement(sql)) {
      for (int i = 0; i < args.length; i++) {
        stmt.setObject(i + 1, args[i]);
      }
      stmt.execute();
    }
  }

  public interface ProcessResultSet {
    void process(ResultSet rs) throws SQLException;
  }

  public void executeQuery(
    String sql,
    ProcessResultSet processResultSet
  ) throws SQLException {
    logger.info("Executing query: " + sql);
    try (var stmt = connection.createStatement()) {
      try (var rs = stmt.executeQuery(sql)) {
        processResultSet.process(rs);
      }
    }
  }

  @Override
  public void close() throws Exception {
    if (connection != null) {
      connection.close();
    }
  }
}
