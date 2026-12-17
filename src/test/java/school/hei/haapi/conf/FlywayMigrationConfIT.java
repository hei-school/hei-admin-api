package school.hei.haapi.conf;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import static school.hei.haapi.conf.FlywayMigrationConf.realignRenumberedLmsTmpPasswordMigration;

import java.util.Map;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Checks that a database still holding the pre-renumbering schema history -- which is production's
 * state, 45.173 being Add_lms_tmp_password_to_user there -- can be migrated up to the current
 * migrations.
 */
@SuppressWarnings("all")
@TestMethodOrder(OrderAnnotation.class)
class FlywayMigrationConfIT {
  private static final String MIGRATIONS = "classpath:db/migration";
  private static final String PROD_SCHEMA_HISTORY = "classpath:db/prod-schema-history";
  private static final String LAST_VERSION_BEFORE_RENUMBERING = "45.172";
  private static final int LMS_TMP_PASSWORD_CHECKSUM = -285325981;

  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:13.9");
  private static JdbcTemplate jdbcTemplate;

  @BeforeAll
  static void beforeAll() {
    POSTGRES.start();
    var dataSource =
        new DriverManagerDataSource(
            POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    jdbcTemplate = new JdbcTemplate(dataSource);

    // production as it was released on 2026-11-18: everything up to 45.172, then
    // Add_lms_tmp_password_to_user applied under its former 45.173 version
    Flyway.configure()
        .dataSource(dataSource)
        .locations(MIGRATIONS)
        .target(MigrationVersion.fromVersion(LAST_VERSION_BEFORE_RENUMBERING))
        .load()
        .migrate();
    Flyway.configure()
        .dataSource(dataSource)
        .locations(PROD_SCHEMA_HISTORY)
        .validateOnMigrate(false)
        .load()
        .migrate();
  }

  @AfterAll
  static void afterAll() {
    POSTGRES.stop();
  }

  @Test
  @Order(1)
  void prod_schema_history_is_the_applied_lms_tmp_password_migration() {
    assertEquals(
        resourceContentOf("db/migration/V45_176__Add_lms_tmp_password_to_user.sql"),
        resourceContentOf("db/prod-schema-history/V45_173__Add_lms_tmp_password_to_user.sql"),
        "the fixture must stay identical to the migration production applied");
    assertEquals(
        LMS_TMP_PASSWORD_CHECKSUM,
        queryForSingleRow("select checksum from flyway_schema_history where version='45.173'")
            .get("checksum"));
  }

  @Test
  @Order(2)
  void migration_fails_without_realignment() {
    var flyway = Flyway.configure().dataSource(dataSource()).locations(MIGRATIONS).load();

    var exception = assertThrows(FlywayValidateException.class, () -> flyway.migrate());

    assertTrue(exception.getMessage().contains("checksum mismatch for migration version 45.173"));
  }

  @Test
  @Order(3)
  void realignment_makes_migration_succeed() {
    assertEquals(1, realignRenumberedLmsTmpPasswordMigration(jdbcTemplate));

    Flyway.configure()
        .dataSource(dataSource())
        .locations(MIGRATIONS)
        .outOfOrder(true)
        .load()
        .migrate();

    var lmsTmpPassword =
        queryForSingleRow(
            "select description, script, checksum from flyway_schema_history"
                + " where version='45.176'");
    assertEquals("Add lms tmp password to user", lmsTmpPassword.get("description"));
    assertEquals("V45_176__Add_lms_tmp_password_to_user.sql", lmsTmpPassword.get("script"));
    assertEquals(LMS_TMP_PASSWORD_CHECKSUM, lmsTmpPassword.get("checksum"));
    assertEquals(
        "Create complaint attachment table",
        queryForSingleRow("select description from flyway_schema_history where version='45.173'")
            .get("description"));

    // the renumbered migration ran once, the ones it was blocking did run
    assertEquals(1, columnCountOf("user", "lms_tmp_password"));
    assertNotNull(
        jdbcTemplate.queryForObject("select to_regclass('complaint_attachment')", String.class));
    assertEquals(
        "NO",
        queryForSingleRow(
                "select is_nullable from information_schema.columns where table_name ="
                    + " 'complaint_attachment' and column_name = 'content_type'")
            .get("is_nullable"));
    assertEquals(1, columnCountOf("complaint", "created_by_id"));
  }

  @Test
  @Order(4)
  void realignment_is_a_no_op_on_an_already_migrated_database() {
    assertEquals(0, realignRenumberedLmsTmpPasswordMigration(jdbcTemplate));
  }

  private static DriverManagerDataSource dataSource() {
    return new DriverManagerDataSource(
        POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
  }

  private static Map<String, Object> queryForSingleRow(String sql) {
    return jdbcTemplate.queryForMap(sql);
  }

  private static int columnCountOf(String table, String column) {
    return jdbcTemplate.queryForObject(
        "select count(*) from information_schema.columns where table_name = ? and column_name = ?",
        Integer.class,
        table,
        column);
  }

  private static String resourceContentOf(String path) {
    try (var stream = FlywayMigrationConfIT.class.getClassLoader().getResourceAsStream(path)) {
      return new String(stream.readAllBytes(), UTF_8);
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }
}
