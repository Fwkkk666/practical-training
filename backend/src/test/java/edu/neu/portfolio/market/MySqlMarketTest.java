package edu.neu.portfolio.market;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
@Transactional
class MySqlMarketTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MarketDemo demo;
    @Autowired ObjectMapper json;

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        String url = System.getenv("TEST_MYSQL_URL");
        if (!url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) {
            throw new IllegalArgumentException("Use a dedicated schema ending in _test");
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("TEST_MYSQL_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("TEST_MYSQL_PASSWORD"));
    }

    private MockHttpSession login(String user) throws Exception {
        var csrf = mvc.perform(get("/api/auth/csrf")).andReturn();
        var token = json.readTree(csrf.getResponse().getContentAsString()).path("data");
        var session = (MockHttpSession) csrf.getRequest().getSession(false);
        var result = mvc.perform(post("/api/auth/login").session(session)
                        .header(token.get("headerName").asText(), token.get("token").asText())
                        .contentType("application/json")
                        .content(json.writeValueAsString(java.util.Map.of("username", user, "password", "PortfolioDemo26!"))))
                .andExpect(status().isOk()).andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    void enforceCustomerRoleAndReportOwnership() throws Exception {
        mvc.perform(get("/api/market")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/market/p1").session(login("advisor1"))).andExpect(status().isForbidden());
        var customer = login("customer1");
        mvc.perform(get("/api/market/p1").session(customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.product.minimum").value("10000.00"))
                .andExpect(jsonPath("$.data.terms.dailyLimit").value("100000.00"))
                .andExpect(jsonPath("$.data.target.funds[0].weight").value("25.00"))
                .andExpect(jsonPath("$.data.report.funds[0].weight").value("26.30"))
                .andExpect(jsonPath("$.data.report.customerId").doesNotExist());
        mvc.perform(get("/api/market/p1?customerId=customer1").session(login("customer2")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.report").isEmpty());
        jdbc.update("UPDATE market_report SET expires_at = CURRENT_TIMESTAMP WHERE id = 'demo-q3'");
        mvc.perform(get("/api/market/p1").session(customer)).andExpect(jsonPath("$.data.report").isEmpty());
        jdbc.update("UPDATE market_report SET expires_at = NULL, disclosure_allowed = FALSE WHERE id = 'demo-q3'");
        mvc.perform(get("/api/market/p1").session(customer)).andExpect(jsonPath("$.data.report").isEmpty());
    }

    @Test
    void rejectHiddenAndStaleVersionsEvenForDirectLinks() throws Exception {
        var customer = login("customer1");
        mvc.perform(get("/api/market/draft").session(customer)).andExpect(status().isNotFound());
        jdbc.update("UPDATE market_product SET synced_version = 1 WHERE id = 'p1'");
        jdbc.update("UPDATE market_product SET sale_open = FALSE WHERE id = 'p2'");
        jdbc.update("UPDATE market_product SET materials_ready = FALSE WHERE id = 'p3'");
        demo.seed();
        for (String id : java.util.List.of("p1", "p2", "p3")) {
            mvc.perform(get("/api/market/" + id).session(customer)).andExpect(status().isNotFound());
        }
        mvc.perform(get("/api/market").session(customer)).andExpect(jsonPath("$.data.total").value(4));
    }

    @Test
    void searchFilterPageAndValidateParameters() throws Exception {
        var customer = login("customer1");
        mvc.perform(get("/api/market?page=2").session(customer)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(2));
        mvc.perform(get("/api/market").param("q","远山").param("risk","R2").session(customer))
                .andExpect(jsonPath("$.data.items[0].product.code").value("100223"))
                .andExpect(jsonPath("$.data.items[0].summary.nav").isEmpty());
        for (var path : java.util.List.of("?size=51", "?page=0", "?risk=R6", "?page=x", "/p1?period=invalid")) {
            mvc.perform(get("/api/market" + path).session(customer)).andExpect(status().isBadRequest());
        }
    }

    @Test
    void performanceOnlyUsesListedDatesAndCurrentSegment() throws Exception {
        jdbc.update("UPDATE market_product SET current_segment=2 WHERE id='p1'");
        jdbc.update("""
                INSERT INTO market_valuation (product_id,segment,valued_at,nav)
                VALUES ('p1',2,'2024-12-30',2),('p1',2,'2026-01-02',1),('p1',2,'2026-02-02',1.05)
                """);
        var result = mvc.perform(get("/api/market/p1?period=all").session(login("customer1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.performance.points.length()").value(2))
                .andReturn();
        var gain = json.readTree(result.getResponse().getContentAsString()).at("/data/performance/gain");
        assertTrue(gain.isTextual());
        assertEquals(0.05, gain.asDouble());
    }
}
