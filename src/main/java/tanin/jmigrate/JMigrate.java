package tanin.jmigrate;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

public class JMigrate implements AutoCloseable {
  private static final Logger logger = Logger.getLogger(JMigrate.class.getName());
  public final AlreadyMigratedScriptService alreadyMigratedScriptService;
  public final DatabaseConnection databaseConnection;
  public final LockService lockService;
  public final InProgressScriptService inProgressScriptService;
  public final MigrateScriptDir migrateScriptDir;
  public final boolean allowExecutingDownScripts;

  @Override
  public void close() throws Exception {
    databaseConnection.close();
  }

  public record MigrateScriptDir(Class<?> classLoader, String path) {
  }

  public static class ExecutingDownScriptForbiddenException extends Exception {
    public ExecutingDownScriptForbiddenException(String message) {
      super(message);
    }
  }

  /**
   * Thrown when a migration script failed midway on a database that cannot roll back DDL statements (MySQL and
   * MariaDB). The database might be partially migrated and needs to be fixed manually.
   */
  public static class PartiallyAppliedScriptException extends Exception {
    public PartiallyAppliedScriptException(String message) {
      super(message);
    }

    public PartiallyAppliedScriptException(String message, Throwable cause) {
      super(message, cause);
    }
  }

  public static void migrate(
    String databaseUrl,
    Class<?> resourceClassLoader,
    String scriptDir,
    boolean allowExecutingDownScripts
  ) throws Exception {
    migrate(databaseUrl, resourceClassLoader, scriptDir, allowExecutingDownScripts, false);
  }

  /**
   * @param allowMultipleStatementsOnMySQL Whether a migration script may contain multiple statements. This only affects
   *                                MySQL and MariaDB, where DDL statements cannot be rolled back. When false (the
   *                                default), each script must contain exactly one statement, so a failed script never
   *                                leaves the database partially migrated.
   */
  public static void migrate(
    String databaseUrl,
    Class<?> resourceClassLoader,
    String scriptDir,
    boolean allowExecutingDownScripts,
    boolean allowMultipleStatementsOnMySQL
  ) throws Exception {
    try (var jmigrate = new JMigrate(databaseUrl, new MigrateScriptDir(resourceClassLoader, scriptDir), allowExecutingDownScripts, allowMultipleStatementsOnMySQL)) {
      jmigrate.migrate();
    }
  }

  public JMigrate(
    String databaseUrl,
    MigrateScriptDir migrateScriptDir,
    boolean allowExecutingDownScripts
  ) throws SQLException, URISyntaxException {
    this(databaseUrl, migrateScriptDir, allowExecutingDownScripts, false);
  }

  public JMigrate(
    String databaseUrl,
    MigrateScriptDir migrateScriptDir,
    boolean allowExecutingDownScripts,
    boolean allowMultipleStatementsOnMySQL
  ) throws SQLException, URISyntaxException {
    this(
      new DatabaseConnection(databaseUrl, allowMultipleStatementsOnMySQL),
      migrateScriptDir,
      allowExecutingDownScripts
    );
  }

  public JMigrate(
    DatabaseConnection databaseConnection,
    MigrateScriptDir migrateScriptDir,
    boolean allowExecutingDownScripts
  ) {
    this(
      new AlreadyMigratedScriptService(databaseConnection),
      new LockService(databaseConnection),
      databaseConnection,
      migrateScriptDir,
      allowExecutingDownScripts
    );
  }

  public JMigrate(
    AlreadyMigratedScriptService alreadyMigratedScriptService,
    LockService lockService,
    DatabaseConnection databaseConnection,
    MigrateScriptDir migrateScriptDir,
    boolean allowExecutingDownScripts
  ) {
    this.lockService = lockService;
    this.inProgressScriptService = new InProgressScriptService(databaseConnection);
    this.databaseConnection = databaseConnection;
    this.alreadyMigratedScriptService = alreadyMigratedScriptService;
    this.migrateScriptDir = migrateScriptDir;
    this.allowExecutingDownScripts = allowExecutingDownScripts;
  }

  public static MigrateScript[] getMigrateScripts(MigrateScriptDir migrateScriptDir) {
    var scripts = new ArrayList<MigrateScript>();
    int fileIndex = 1;
    while (true) {
      try (InputStream is = migrateScriptDir.classLoader.getResourceAsStream(migrateScriptDir.path + "/" + fileIndex + ".sql")) {
        if (is == null) {
          break;
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
          String[] upAndDown = extractUpAndDownScripts(reader.lines().toArray(String[]::new));
          scripts.add(new MigrateScript(fileIndex, upAndDown[0], upAndDown[1]));
        }
      } catch (IOException e) {
        throw new RuntimeException(e);
      }

      fileIndex++;
    }

    return scripts.toArray(new MigrateScript[0]);
  }

  public void setUpIfNeeded() throws SQLException {
    var dialect = databaseConnection.getDialect();

    // The identifiers are intentionally unquoted because MySQL treats double-quoted strings as string literals.
    databaseConnection.execute("""
      CREATE TABLE IF NOT EXISTS jmigrate_already_migrated_script
      (
          id          INT       NOT NULL PRIMARY KEY,
          up_script   %s        NOT NULL,
          down_script %s        NOT NULL,
          applied_at  %s        NOT NULL
      )""".formatted(dialect.textType, dialect.textType, dialect.timestampType));

    databaseConnection.execute("""
      CREATE TABLE IF NOT EXISTS jmigrate_lock
      (
          locked      BOOL      NOT NULL UNIQUE,
          salt        %s        NOT NULL,
          acquired_at %s        NOT NULL
      )""".formatted(dialect.textType, dialect.timestampType));

    if (!dialect.supportsTransactionalDdl) {
      databaseConnection.execute("""
        CREATE TABLE IF NOT EXISTS jmigrate_in_progress_script
        (
            id          INT       NOT NULL,
            direction   %s        NOT NULL,
            script      %s        NOT NULL,
            started_at  %s        NOT NULL
        )""".formatted(dialect.textType, dialect.textType, dialect.timestampType));
    }
  }

  public void migrate() throws SQLException, InterruptedException, TimeoutException, ExecutingDownScriptForbiddenException, PartiallyAppliedScriptException {
    setUpIfNeeded();

    lockService.lock(() -> {
      ensureNoPartiallyAppliedScript();

      var migrateScripts = getMigrateScripts(migrateScriptDir);
      var alreadyMigratedScripts = alreadyMigratedScriptService.getAll();

      int startIndex = migrateScripts.length;
      for (var i = 0; i < migrateScripts.length; i++) {
        if (i >= alreadyMigratedScripts.length) {
          startIndex = i;
          break;
        }

        if (!alreadyMigratedScripts[i].up().equals(migrateScripts[i].up())) {
          startIndex = i;
          break;
        }
      }

      applyDown(alreadyMigratedScripts, startIndex, migrateScripts);
      applyUp(migrateScripts, startIndex);
    });
  }

  private static String describe(int id, InProgressScript.Direction direction) {
    return "the " + (direction == InProgressScript.Direction.UP ? "up" : "down") + " script of " + id + ".sql";
  }

  private static String buildPartiallyAppliedMessage(int id, InProgressScript.Direction direction) {
    var scriptDesc = describe(id, direction);
    return "Executing " + scriptDesc + " failed midway, and the database might be partially migrated." +
      " MySQL and MariaDB cannot roll back DDL statements (e.g. CREATE, ALTER, DROP), so some statements of the script might have been applied." +
      " Please inspect the database and manually revert the applied statements, so the database is in the state before " + scriptDesc + " was executed." +
      " Then, delete the row (id=" + id + ", direction=" + direction.name() + ") from the table `jmigrate_in_progress_script` and run JMigrate again." +
      " To avoid this situation, we recommend having only one DDL statement per migration script on MySQL and MariaDB.";
  }

  public void ensureNoPartiallyAppliedScript() throws SQLException, PartiallyAppliedScriptException {
    if (databaseConnection.getDialect().supportsTransactionalDdl) {
      return;
    }

    var inProgressScripts = inProgressScriptService.getAll();
    if (inProgressScripts.length > 0) {
      var script = inProgressScripts[0];
      throw new PartiallyAppliedScriptException(buildPartiallyAppliedMessage(script.id(), script.direction()));
    }
  }

  /**
   * Executes the script and records it in a single transaction. On databases where DDL cannot be rolled back and
   * multiple statements per script are allowed, the script is marked as in-progress beforehand, so a failure midway
   * can be detected and reported. With one statement per script, a failed script changes nothing (a single DDL
   * statement is atomic since MySQL 8.0), so no tracking is needed.
   */
  private void executeScript(
    int id,
    InProgressScript.Direction direction,
    String script,
    DatabaseConnection.Transaction recordScript
  ) throws PartiallyAppliedScriptException {
    var scriptDesc = describe(id, direction);
    boolean trackProgress;
    try {
      trackProgress = !databaseConnection.getDialect().supportsTransactionalDdl && databaseConnection.allowMultipleStatementsOnMySQL;
      if (trackProgress) {
        inProgressScriptService.insert(id, direction, script);
      }
    } catch (Exception e) {
      logger.log(Level.SEVERE, "An error occurred before executing " + scriptDesc, e);
      throw new RuntimeException(e);
    }

    try {
      databaseConnection.inTransaction(() -> {
        databaseConnection.executeScript(script);
        recordScript.run();
        if (trackProgress) {
          inProgressScriptService.remove(id, direction);
        }
      });
    } catch (Exception e) {
      logger.log(Level.SEVERE, "An error occurred while executing " + scriptDesc, e);
      if (trackProgress) {
        throw new PartiallyAppliedScriptException(
          buildPartiallyAppliedMessage(id, direction) + " The error was: " + e.getMessage(),
          e
        );
      }
      if (isPossiblyMultipleStatementsError(e)) {
        throw new RuntimeException(
          "Executing " + scriptDesc + " failed with a syntax error: " + e.getMessage() +
            " If the script contains multiple statements, please note that only one statement per script is allowed on MySQL and MariaDB by default" +
            " because they cannot roll back DDL statements (e.g. CREATE, ALTER, DROP)." +
            " Please split the script into multiple scripts, or set `allowMultipleStatementsOnMySQL` to true." +
            " See more: https://github.com/tanin47/jmigrate?tab=readme-ov-file#mysql-and-its-limitation-on-ddl",
          e
        );
      }
      throw new RuntimeException(e);
    }
  }

  private boolean isPossiblyMultipleStatementsError(Exception e) {
    try {
      return e instanceof SQLException sqlException
        && sqlException.getErrorCode() == 1064 // ER_PARSE_ERROR
        && databaseConnection.getDialect() == Dialect.MYSQL
        && !databaseConnection.allowMultipleStatementsOnMySQL;
    } catch (SQLException ignored) {
      return false;
    }
  }

  public void applyUp(MigrateScript[] migrateScripts, int startIndex) throws PartiallyAppliedScriptException {
    for (var i = startIndex; i < migrateScripts.length; i++) {
      var migrateScript = migrateScripts[i];
      logger.info("Applying the up script of " + migrateScript.id() + ".sql");
      executeScript(
        migrateScript.id(),
        InProgressScript.Direction.UP,
        migrateScript.up(),
        () -> alreadyMigratedScriptService.insert(migrateScript)
      );
      logger.info("Applied the up script of " + migrateScript.id() + ".sql");
    }
  }

  public void applyDown(
    AlreadyMigratedScript[] alreadyMigratedScripts,
    int leastRollbackedIndex,
    MigrateScript[] migrateScripts
  ) throws ExecutingDownScriptForbiddenException, PartiallyAppliedScriptException {
    for (var i = alreadyMigratedScripts.length - 1; i >= leastRollbackedIndex; i--) {
      if (!allowExecutingDownScripts) {
        var scriptFilename = alreadyMigratedScripts[leastRollbackedIndex].id() + ".sql";
        throw new ExecutingDownScriptForbiddenException(
          scriptFilename + " has changed, but executing down scripts is forbidden (`allowExecutingDownScripts` is false)." +
            " In production, `allowExecutingDownScripts` should be false. You can fix it by either reverting " + scriptFilename + " or modifying the database table `jmigrate_already_migrated_script`." +
            " In development, you should set `allowExecutingDownScripts` to true. See more: https://github.com/tanin47/jmigrate?tab=readme-ov-file#how-to-use-it"
        );
      }

      var alreadyMigratedScript = alreadyMigratedScripts[i];
      logger.info("Applying the down script of " + alreadyMigratedScript.id() + ".sql (previous version)");
      executeScript(
        alreadyMigratedScript.id(),
        InProgressScript.Direction.DOWN,
        alreadyMigratedScript.down(),
        () -> alreadyMigratedScriptService.remove(alreadyMigratedScript)
      );
      logger.info("Applied the down script of " + alreadyMigratedScript.id() + ".sql (previous version)");
    }
  }

  private static final Pattern UP_MARKER = Pattern.compile("#\\s*---\\s*!Ups");
  private static final Pattern DOWN_MARKER = Pattern.compile("#\\s*---\\s*!Downs");

  public static String[] extractUpAndDownScripts(String[] lines) {
    StringBuilder up = new StringBuilder();
    StringBuilder down = new StringBuilder();

    var current = "none";

    for (String line : lines) {
      if (UP_MARKER.matcher(line.trim()).matches()) {
        current = "up";
      } else if (DOWN_MARKER.matcher(line.trim()).matches()) {
        current = "down";
      } else if (current.equals("up")) {
        up.append(line.stripTrailing());
        up.append('\n');
      } else if (current.equals("down")) {
        down.append(line.stripTrailing());
        down.append('\n');
      }
    }

    return new String[]{up.toString().trim(), down.toString().trim()};
  }
}
