package tanin.jmigrate;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;

/**
 * Tracks the script being executed on databases where DDL statements cannot be rolled back (MySQL and MariaDB).
 * A row is inserted (and committed) before a script runs and removed in the same transaction that records the script
 * as migrated (or un-migrated). If the script fails midway, the row stays, and JMigrate refuses to run until
 * a human resolves the partially applied script.
 */
public class InProgressScriptService {
  public DatabaseConnection connection;

  InProgressScriptService(DatabaseConnection connection) {
    this.connection = connection;
  }

  public InProgressScript[] getAll() throws SQLException {
    var result = new ArrayList<InProgressScript>();

    connection.executeQuery(
      "SELECT id, direction, script, started_at FROM jmigrate_in_progress_script ORDER BY started_at ASC",
      rs -> {
        while (rs.next()) {
          result.add(new InProgressScript(
            rs.getInt("id"),
            InProgressScript.Direction.valueOf(rs.getString("direction")),
            rs.getString("script"),
            rs.getTimestamp("started_at").toInstant()
          ));
        }
      }
    );

    return result.toArray(new InProgressScript[0]);
  }

  public void insert(int id, InProgressScript.Direction direction, String script) throws SQLException {
    connection.execute(
      "INSERT INTO jmigrate_in_progress_script (id, direction, script, started_at) VALUES (?, ?, ?, ?)",
      new Object[]{
        id,
        direction.name(),
        script,
        new Timestamp(Instant.now().toEpochMilli())
      }
    );
  }

  public void remove(int id, InProgressScript.Direction direction) throws SQLException {
    connection.execute(
      "DELETE FROM jmigrate_in_progress_script WHERE id = ? AND direction = ?",
      new Object[]{id, direction.name()}
    );
  }
}
