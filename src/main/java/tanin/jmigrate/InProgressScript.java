package tanin.jmigrate;

import java.time.Instant;

public record InProgressScript(int id, Direction direction, String script, Instant startedAt) {
  public enum Direction {
    UP, DOWN
  }
}
