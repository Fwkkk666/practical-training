package edu.neu.portfolio.allocation;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.*;

/** Supply two NEW dedicated empty *_test schemas. Never clean or drop an existing schema. */
class PortfolioMigrationMySqlTest {
    @Test
    @EnabledIfEnvironmentVariable(named = "MIGRATION_EMPTY_MYSQL_URL", matches = "jdbc:mysql:.*")
    void initializesAnEmptySchemaWithExplicitSamplesAndClosedDefaults() {
        var url = dedicatedUrl("MIGRATION_EMPTY_MYSQL_URL");
        var jdbc = jdbc(url);
        requireEmpty(jdbc);
        migrations(url).load().migrate();
        var versions = jdbc.queryForList("SELECT version FROM flyway_schema_history WHERE success = TRUE", String.class);
        assertTrue(versions.containsAll(List.of("20261222090000", "20261229120000", "20261229130000",
                "20261229140000", "20261229150004")), "Missing product, allocation or review migration");
        assertKnownSamples(jdbc);
        jdbc.update("INSERT INTO fund_pool(code,name,category) VALUES('099999','默认资料验收','债券类')");
        assertBlocked(jdbc, "099999");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "MIGRATION_UPGRADE_MYSQL_URL", matches = "jdbc:mysql:.*")
    void upgradesThePreviousSchemaWithoutLosingConfigurationOrUndoingRevocations() {
        var url = dedicatedUrl("MIGRATION_UPGRADE_MYSQL_URL");
        var jdbc = jdbc(url);
        requireEmpty(jdbc);
        migrations(url).target("20261229130000").load().migrate();
        jdbc.update("INSERT INTO fund_pool(code,name,category) VALUES('099999','旧版缺资料验收','债券类')");
        assertTrue(jdbc.queryForObject("SELECT authorized FROM fund_pool WHERE code='099999'", Boolean.class));
        jdbc.update("UPDATE fund_pool SET authorized=FALSE, admission_ready=FALSE WHERE code='010204'");
        jdbc.update("INSERT INTO app_user(id,username,display_name,password_hash) VALUES('22222222-2222-4222-8222-222222222222','migration-test','迁移验收','not-a-login-hash')");
        jdbc.update("""
                INSERT INTO portfolio_product(id,code,owner_id,name,risk_level,strategy_code,feature_code,status,version,created_at,updated_at)
                VALUES('33333333-3333-4333-8333-333333333333','MIGRATION3','22222222-2222-4222-8222-222222222222',
                       '升级保留配置','R3','BALANCED','BALANCED','DRAFT',7,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))
                """);
        jdbc.update("INSERT INTO portfolio_product_config(product_id,cash_weight,updated_at,concentration_note) VALUES('33333333-3333-4333-8333-333333333333',85,UTC_TIMESTAMP(6),'原有说明')");
        jdbc.update("INSERT INTO portfolio_product_config_fund(product_id,fund_code,fund_name,category,weight) VALUES('33333333-3333-4333-8333-333333333333','099999','旧版缺资料验收','债券类',15)");
        migrations(url).load().migrate();
        assertBlocked(jdbc, "099999");
        assertFalse(jdbc.queryForObject("SELECT authorized FROM fund_pool WHERE code='010204'", Boolean.class));
        assertFalse(jdbc.queryForObject("SELECT admission_ready FROM fund_pool WHERE code='010204'", Boolean.class));
        assertEquals(7, jdbc.queryForObject("SELECT version FROM portfolio_product WHERE code='MIGRATION3'", Integer.class));
        assertEquals("85.00", jdbc.queryForObject("SELECT cash_weight FROM portfolio_product_config", String.class));
        assertEquals("原有说明", jdbc.queryForObject("SELECT concentration_note FROM portfolio_product_config", String.class));
        assertEquals("15.00", jdbc.queryForObject("SELECT weight FROM portfolio_product_config_fund", String.class));
        // Re-running migration validates old checksums and performs no additional writes.
        assertEquals(0, migrations(url).load().migrate().migrationsExecuted);
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration migrations(String url) {
        return Flyway.configure().dataSource(url, System.getenv("TEST_MYSQL_USER"), System.getenv("TEST_MYSQL_PASSWORD"))
                .locations("classpath:db/migration").cleanDisabled(true);
    }
    private static String dedicatedUrl(String variable) {
        var url = System.getenv(variable);
        if (!url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) {
            throw new IllegalArgumentException("Use a new dedicated *_test schema for " + variable);
        }
        assertNotEquals(System.getenv("TEST_MYSQL_URL"), url, "Migration tests require their own empty schemas");
        return url;
    }
    private static JdbcTemplate jdbc(String url) {
        return new JdbcTemplate(new DriverManagerDataSource(url, System.getenv("TEST_MYSQL_USER"), System.getenv("TEST_MYSQL_PASSWORD")));
    }
    private static void requireEmpty(JdbcTemplate jdbc) {
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()", Integer.class),
                "Refusing to run migration initialization against a nonempty schema");
    }
    private static void assertKnownSamples(JdbcTemplate jdbc) {
        assertEquals(5, jdbc.queryForObject("SELECT COUNT(*) FROM fund_pool WHERE authorized=TRUE AND admission_ready=TRUE AND risk_level BETWEEN 1 AND 5", Integer.class));
        assertEquals(List.of(3,3,2,2,1), jdbc.queryForList("SELECT risk_level FROM fund_pool ORDER BY code", Integer.class));
    }
    private static void assertBlocked(JdbcTemplate jdbc, String code) {
        assertEquals(0, jdbc.queryForObject("SELECT risk_level FROM fund_pool WHERE code=?", Integer.class, code));
        assertFalse(jdbc.queryForObject("SELECT authorized FROM fund_pool WHERE code=?", Boolean.class, code));
        assertFalse(jdbc.queryForObject("SELECT admission_ready FROM fund_pool WHERE code=?", Boolean.class, code));
    }
}
