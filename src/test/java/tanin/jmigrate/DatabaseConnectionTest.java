package tanin.jmigrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class DatabaseConnectionTest {
  @Test
  void removeQueryParameter() {
    assertEquals("jdbc:mariadb://host/db", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db", "allowMultiQueries"));
    assertEquals("jdbc:mariadb://host/db", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db?allowMultiQueries=true", "allowMultiQueries"));
    assertEquals("jdbc:mariadb://host/db?user=a", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db?allowMultiQueries=true&user=a", "allowMultiQueries"));
    assertEquals("jdbc:mariadb://host/db?user=a", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db?user=a&ALLOWMULTIQUERIES=true", "allowMultiQueries"));
    assertEquals("jdbc:mariadb://host/db?user=a&password=b", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db?user=a&allowMultiQueries&password=b", "allowMultiQueries"));
    assertEquals("jdbc:mariadb://host/db?user=a&allowMultiQueriesX=1", DatabaseConnection.removeQueryParameter("jdbc:mariadb://host/db?user=a&allowMultiQueriesX=1", "allowMultiQueries"));
  }
}
