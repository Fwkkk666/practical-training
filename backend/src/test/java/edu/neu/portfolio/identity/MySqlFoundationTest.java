package edu.neu.portfolio.identity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
class MySqlFoundationTest {
    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        var url = System.getenv("TEST_MYSQL_URL");
        if (!url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) {
            throw new IllegalArgumentException("Use a dedicated MySQL schema ending in _test");
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("TEST_MYSQL_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("TEST_MYSQL_PASSWORD"));
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired DemoAccounts demo;
    @Autowired PasswordEncoder passwords;
    @Autowired MockMvc mvc;

    @Test
    @Transactional
    void migrationAndRepeatedDemoStartupPreserveIdentityAndEdits() {
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '20261222090000' AND success = TRUE",
                Integer.class));
        var id = jdbc.queryForObject("SELECT id FROM app_user WHERE username = 'advisor1'", String.class);
        var changedHash = passwords.encode("test-changed-password");
        jdbc.update("UPDATE app_user SET display_name = ?, enabled = FALSE, password_hash = ? WHERE id = ?",
                "已修改", changedHash, id);
        demo.run(new DefaultApplicationArguments());
        assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM app_user", Integer.class));
        assertEquals(6, jdbc.queryForObject("SELECT COUNT(*) FROM app_user_role", Integer.class));
        var record = jdbc.queryForMap("SELECT * FROM app_user WHERE username = 'advisor1'");
        assertEquals(id, record.get("id"));
        assertEquals("已修改", record.get("display_name"));
        assertEquals(false, record.get("enabled"));
        assertEquals(changedHash, record.get("password_hash"));
    }

    @Test
    void exposesHealthAndRejectsAnonymousProtectedGet() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.database").value("up"));
        mvc.perform(get("/api/reviews/access")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
