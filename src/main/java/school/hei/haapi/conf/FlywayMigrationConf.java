package school.hei.haapi.conf;

import java.sql.ResultSet;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

@Slf4j
@Configuration
public class FlywayMigrationConf {
  public static final String SCHEMA_HISTORY_TABLE = "flyway_schema_history";
  private static final String REALIGN_SQL =
      "update flyway_schema_history set version = ?, description = ?, script = ?"
          + " where version = ? and checksum = ?";
  private static final String RENUMBERED_VERSION = "45.173";
  private static final int RENUMBERED_CHECKSUM = -285325981;
  private static final String CURRENT_VERSION = "45.176";
  private static final String CURRENT_DESCRIPTION = "Add lms tmp password to user";
  private static final String CURRENT_SCRIPT = "V45_176__Add_lms_tmp_password_to_user.sql";

  @Bean
  public FlywayMigrationStrategy flywayMigrationStrategy() {
    return flyway -> {
      var configuration = flyway.getConfiguration();
      if (SCHEMA_HISTORY_TABLE.equals(configuration.getTable())) {
        realignRenumberedLmsTmpPasswordMigration(new JdbcTemplate(configuration.getDataSource()));
      }
      flyway.migrate();
    };
  }

  public static int realignRenumberedLmsTmpPasswordMigration(JdbcTemplate jdbcTemplate) {
    if (!schemaHistoryTableExists(jdbcTemplate)) {
      return 0;
    }
    int realigned =
        jdbcTemplate.update(
            REALIGN_SQL,
            CURRENT_VERSION,
            CURRENT_DESCRIPTION,
            CURRENT_SCRIPT,
            RENUMBERED_VERSION,
            RENUMBERED_CHECKSUM);
    if (realigned > 0) {
      log.warn(
          "Flyway schema history realigned: migration {} was applied as {}, now renumbered to {}",
          CURRENT_SCRIPT,
          RENUMBERED_VERSION,
          CURRENT_VERSION);
    }
    return realigned;
  }

  private static boolean schemaHistoryTableExists(JdbcTemplate jdbcTemplate) {
    return Boolean.TRUE.equals(
        jdbcTemplate.execute(
            (ConnectionCallback<Boolean>)
                connection -> {
                  try (ResultSet tables =
                      connection.getMetaData().getTables(null, null, SCHEMA_HISTORY_TABLE, null)) {
                    return tables.next();
                  }
                }));
  }
}
