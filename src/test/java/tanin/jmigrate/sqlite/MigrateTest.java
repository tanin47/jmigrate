package tanin.jmigrate.sqlite;

import org.junit.jupiter.api.Test;
import tanin.jmigrate.JMigrate;

import static org.junit.jupiter.api.Assertions.*;

public class MigrateTest extends Base {
  @Test
  void migrateAndAutoRollback() throws Exception {
    // We want to test the static method:
    JMigrate.migrate(DATABASE_URL, MigrateTest.class, "/sqlite/testsql", true);

    var scriptDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/sqlite/testsql");
    var migrate = new JMigrate(DATABASE_URL, scriptDir, true);
    var scripts = JMigrate.getMigrateScripts(scriptDir);
    var alreadyMigratedScripts = migrate.alreadyMigratedScriptService.getAll();
    assertSameScripts(scripts, alreadyMigratedScripts);

    // Simulate changing 2.sql
    migrate.databaseConnection.execute("UPDATE jmigrate_already_migrated_script SET up_script = 'something else' WHERE id = 2;");
    alreadyMigratedScripts = migrate.alreadyMigratedScriptService.getAll();
    assertEquals("something else", alreadyMigratedScripts[1].up());

    // The previous scripts are reverted, and the new scripts are applied.
    migrate.migrate();
    alreadyMigratedScripts = migrate.alreadyMigratedScriptService.getAll();
    assertSameScripts(scripts, alreadyMigratedScripts);

    migrate.databaseConnection.executeQuery("SELECT * FROM jmigrate_lock", rs -> {
      assertFalse(rs.next()); // no lock
    });

    // Simulate changing 2.sql but not disallowing rollback
    migrate.databaseConnection.execute("UPDATE jmigrate_already_migrated_script SET up_script = 'something else' WHERE id = 2;");
    alreadyMigratedScripts = migrate.alreadyMigratedScriptService.getAll();
    assertEquals("something else", alreadyMigratedScripts[1].up());

   var ex = assertThrows(
     JMigrate.ExecutingDownScriptForbiddenException.class,
     () -> JMigrate.migrate(DATABASE_URL, MigrateTest.class, "/sqlite/testsql", false)
   );
   assertTrue(ex.getMessage().contains("2.sql"));
  }

  private static String tables(tanin.jmigrate.DatabaseConnection conn) throws Exception {
    var result = new String[1];
    conn.executeQuery(
      "SELECT group_concat(name, ',') FROM (SELECT name FROM sqlite_master WHERE type IN ('table', 'trigger') AND name LIKE 'jmigrate_%_%' AND name NOT LIKE 'jmigrate_already%' AND name NOT LIKE 'jmigrate_lock' ORDER BY name)",
      rs -> {
        rs.next();
        result[0] = rs.getString(1);
      }
    );
    return result[0];
  }

  @Test
  void executeAllStatementsInScript() throws Exception {
    var scriptDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/sqlite/multisql");
    try (var migrate = new JMigrate(DATABASE_URL, scriptDir, true)) {
      migrate.migrate();

      assertEquals("jmigrate_multi_first,jmigrate_multi_second,jmigrate_multi_trigger", tables(migrate.databaseConnection));
      // Both inserts in 2.sql are executed, and the trigger copies them.
      migrate.databaseConnection.executeQuery("SELECT COUNT(*) FROM jmigrate_multi_second", rs -> {
        rs.next();
        assertEquals(2, rs.getInt(1));
      });

      // All the statements in the down scripts are executed as well.
      migrate.databaseConnection.execute("UPDATE jmigrate_already_migrated_script SET up_script = 'something else' WHERE id = 1");
      migrate.applyDown(migrate.alreadyMigratedScriptService.getAll(), 0, JMigrate.getMigrateScripts(scriptDir));
      assertNull(tables(migrate.databaseConnection));
    }
  }

  @Test
  void rollbackFailedScriptEntirely() throws Exception {
    var scriptDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/sqlite/failsql");
    try (var migrate = new JMigrate(DATABASE_URL, scriptDir, true)) {
      assertThrows(RuntimeException.class, migrate::migrate);

      // SQLite supports transactional DDL, so the first CREATE TABLE is rolled back as well.
      assertNull(tables(migrate.databaseConnection));
      assertEquals(0, migrate.alreadyMigratedScriptService.getAll().length);
    }
  }

  @Test
  void getMigrateScripts() {
    var scripts = JMigrate.getMigrateScripts(new JMigrate.MigrateScriptDir(MigrateTest.class, "/sqlite/testsql"));
    assertEquals(3, scripts.length);

    assertEquals(1, scripts[0].id());
    assertEquals(
      """
        CREATE TABLE "jmigrate_test_user"
        (
            id INTEGER PRIMARY KEY,
            username TEXT NOT NULL,
            hashed_password TEXT NOT NULL,
            password_expired_at TIMESTAMP
        );
        """.trim(),
      scripts[0].up()
    );
    assertEquals(
      "DROP TABLE \"jmigrate_test_user\";",
      scripts[0].down()
    );

    assertEquals(2, scripts[1].id());
    assertEquals(
      "ALTER TABLE \"jmigrate_test_user\" DROP COLUMN \"password_expired_at\";",
      scripts[1].up()
    );
    assertEquals(
      "ALTER TABLE \"jmigrate_test_user\" ADD COLUMN \"password_expired_at\" TIMESTAMP;",
      scripts[1].down()
    );

    assertEquals(3, scripts[2].id());
    assertEquals(
      "ALTER TABLE \"jmigrate_test_user\" ADD COLUMN \"age\" INT;",
      scripts[2].up()
    );
    assertEquals(
      "ALTER TABLE \"jmigrate_test_user\" DROP COLUMN \"age\";",
      scripts[2].down()
    );
  }
}
