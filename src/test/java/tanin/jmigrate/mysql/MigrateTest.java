package tanin.jmigrate.mysql;

import org.junit.jupiter.api.Test;
import tanin.jmigrate.InProgressScript;
import tanin.jmigrate.JMigrate;

import static org.junit.jupiter.api.Assertions.*;

public class MigrateTest extends Base {
  @Test
  void migrateAndAutoRollback() throws Exception {
    // We want to test the static method:
    JMigrate.migrate(DATABASE_URL, MigrateTest.class, "/mysql/testsql", false);

    var scriptDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/testsql");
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
    assertEquals(0, migrate.inProgressScriptService.getAll().length);

    // Simulate changing 2.sql but disallowing rollback
    migrate.databaseConnection.execute("UPDATE jmigrate_already_migrated_script SET up_script = 'something else' WHERE id = 2;");

    var ex = assertThrows(
      JMigrate.ExecutingDownScriptForbiddenException.class,
      () -> JMigrate.migrate(DATABASE_URL, MigrateTest.class, "/mysql/testsql", false)
    );
    assertTrue(ex.getMessage().contains("2.sql"));
    migrate.close();
  }

  @Test
  void reportPartiallyAppliedScript() throws Exception {
    var partialDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/partialsql");
    var migrate = new JMigrate(DATABASE_URL, partialDir, true, true);

    // The first CREATE TABLE succeeds and cannot be rolled back. The second one fails.
    var ex = assertThrows(JMigrate.PartiallyAppliedScriptException.class, migrate::migrate);
    assertTrue(ex.getMessage().contains("the up script of 1.sql failed midway"), ex.getMessage());
    assertTrue(ex.getMessage().contains("NON_EXISTENT_TYPE"), ex.getMessage());
    assertNotNull(ex.getCause());

    assertTrue(tableExists(migrate.databaseConnection, "jmigrate_partial_first"));
    assertFalse(tableExists(migrate.databaseConnection, "jmigrate_partial_second"));
    assertEquals(0, migrate.alreadyMigratedScriptService.getAll().length);

    var inProgressScripts = migrate.inProgressScriptService.getAll();
    assertEquals(1, inProgressScripts.length);
    assertEquals(1, inProgressScripts[0].id());
    assertEquals(InProgressScript.Direction.UP, inProgressScripts[0].direction());

    // The lock is released.
    migrate.databaseConnection.executeQuery("SELECT * FROM jmigrate_lock", rs -> {
      assertFalse(rs.next());
    });

    // JMigrate refuses to run any migration until the partially applied script is resolved.
    var validDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/testsql");
    var blocked = new JMigrate(DATABASE_URL, validDir, true, true);
    var ex2 = assertThrows(JMigrate.PartiallyAppliedScriptException.class, blocked::migrate);
    assertTrue(ex2.getMessage().contains("the up script of 1.sql failed midway"), ex2.getMessage());
    assertTrue(ex2.getMessage().contains("jmigrate_in_progress_script"), ex2.getMessage());
    assertFalse(tableExists(blocked.databaseConnection, "jmigrate_test_user"));

    // A human reverts the partial changes and removes the in-progress row.
    blocked.databaseConnection.execute("DROP TABLE jmigrate_partial_first");
    blocked.databaseConnection.execute("DELETE FROM jmigrate_in_progress_script");

    blocked.migrate();
    assertSameScripts(JMigrate.getMigrateScripts(validDir), blocked.alreadyMigratedScriptService.getAll());

    migrate.close();
    blocked.close();
  }

  @Test
  void rejectMultipleStatementsByDefault() throws Exception {
    var multiDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/multisql");

    // allowMultiQueries=true in the URL must not bypass the default.
    for (var url : new String[]{DATABASE_URL, "jdbc:mysql://127.0.0.1:3306/jmigrate_test?user=jmigrate_test_user&password=test&allowMultiQueries=true"}) {
      try (var migrate = new JMigrate(url, multiDir, true)) {
        var ex = assertThrows(RuntimeException.class, migrate::migrate);
        assertTrue(ex.getMessage().contains("only one statement per script is allowed"), ex.getMessage());
        assertTrue(ex.getMessage().contains("the up script of 1.sql"), ex.getMessage());

        // MySQL rejects the whole script, so nothing is applied, and nothing is reported as partially applied.
        assertFalse(tableExists(migrate.databaseConnection, "jmigrate_multi_first"));
        assertEquals(0, migrate.alreadyMigratedScriptService.getAll().length);
        assertEquals(0, migrate.inProgressScriptService.getAll().length);
      }
    }
  }

  @Test
  void allowMultipleStatementsOnMySQLWhenOptedIn() throws Exception {
    JMigrate.migrate(DATABASE_URL, MigrateTest.class, "/mysql/multisql", false, true);

    var multiDir = new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/multisql");
    try (var migrate = new JMigrate(DATABASE_URL, multiDir, false, true)) {
      assertTrue(tableExists(migrate.databaseConnection, "jmigrate_multi_first"));
      assertTrue(tableExists(migrate.databaseConnection, "jmigrate_multi_second"));
      assertSameScripts(JMigrate.getMigrateScripts(multiDir), migrate.alreadyMigratedScriptService.getAll());
      assertEquals(0, migrate.inProgressScriptService.getAll().length);
    }
  }

  @Test
  void getMigrateScripts() {
    var scripts = JMigrate.getMigrateScripts(new JMigrate.MigrateScriptDir(MigrateTest.class, "/mysql/testsql"));
    assertEquals(3, scripts.length);
    assertEquals(
      "ALTER TABLE `jmigrate_test_user` DROP COLUMN `password_expired_at`;",
      scripts[1].up()
    );
  }
}
