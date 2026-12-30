package edu.neu.portfolio.market;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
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
    @Autowired MarketService service;
    @Autowired NamedParameterJdbcTemplate named;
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
                .andExpect(jsonPath("$.data.report.customerId").doesNotExist())
                .andExpect(jsonPath("$..ownerId").doesNotExist())
                .andExpect(jsonPath("$..reviewReason").doesNotExist())
                .andExpect(jsonPath("$..concentrationNote").doesNotExist());
        mvc.perform(get("/api/market/p1?customerId=customer1").session(login("customer2")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.report").isEmpty());
        jdbc.update("UPDATE market_report SET agreement_active=FALSE WHERE id='demo-q3'");
        mvc.perform(get("/api/market/p1").session(customer)).andExpect(jsonPath("$.data.report").isEmpty());
        jdbc.update("UPDATE market_report SET agreement_active=TRUE,released_at=NOW()+INTERVAL 1 DAY WHERE id='demo-q3'");
        mvc.perform(get("/api/market/p1").session(customer)).andExpect(jsonPath("$.data.report").isEmpty());
        jdbc.update("UPDATE market_report SET released_at=NOW(), expires_at = CURRENT_TIMESTAMP WHERE id = 'demo-q3'");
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
    @Test
    void missingCurrentTargetsDisappearsBeforePaginationAndReturns404() throws Exception {
        var user = login("customer1");
        jdbc.update("UPDATE market_product SET version=3,synced_version=3 WHERE id='p1'");
        mvc.perform(get("/api/market?page=1&size=5").session(user))
                .andExpect(jsonPath("$.data.total").value(6))
                .andExpect(jsonPath("$.data.items[0].product.id").value("p2"))
                .andExpect(jsonPath("$.data.items[4].product.id").value("p6"));
        mvc.perform(get("/api/market?q=100217").session(user)).andExpect(jsonPath("$.data.total").value(0));
        mvc.perform(get("/api/market/p1?period=3m").session(user)).andExpect(status().isNotFound());
        mvc.perform(get("/api/market/p7").session(user)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.performance.points").isEmpty())
                .andExpect(jsonPath("$.data.target.funds").isNotEmpty())
                .andExpect(jsonPath("$.data.report").isEmpty());
    }

    @Test
    void incompleteOrReweightedAndNotYetEffectiveProductsAreHidden() throws Exception {
        jdbc.update("UPDATE market_target SET weight=IF(code='010201',24,16) WHERE product_id='p1' AND code IN ('010201','010202')");
        jdbc.update("UPDATE market_product SET cash=5.01 WHERE id='p2'");
        jdbc.update("UPDATE market_product SET effective_at=CURRENT_DATE+INTERVAL 1 DAY WHERE id='p3'");
        jdbc.update("UPDATE market_product SET listed_at=CURRENT_DATE+INTERVAL 1 DAY WHERE id='p4'");
        jdbc.update("UPDATE market_product SET status='DELISTED' WHERE id='p5'");
        jdbc.update("UPDATE market_product SET sale_open=FALSE,synced_version=NULL WHERE id='p6'");
        jdbc.update("UPDATE market_product SET synced_version=version WHERE id='p6'");
        jdbc.update("DELETE FROM market_target WHERE product_id='p7'");
        jdbc.update("UPDATE market_product SET cash=100 WHERE id='p7'");
        var user = login("customer1");
        mvc.perform(get("/api/market").session(user)).andExpect(jsonPath("$.data.total").value(0));
        for (int n = 1; n <= 7; n++) {
            mvc.perform(get("/api/market/p" + n).session(user)).andExpect(status().isNotFound());
        }
    }

    @Test
    void sharedBenchmarkRepairIsRepeatableAndLimitedToMarkedSamples() {
        var original = service.detail("p1", "3m", "none").performance().points();
        assertEquals(66, original.size());
        var expected = original.stream().map(Performance.Point::benchmark).toList();
        assertNotNull(expected.getLast());
        assertEquals(expected, service.detail("p2", "3m", "none").performance().points()
                .stream().map(Performance.Point::benchmark).toList());
        jdbc.update("UPDATE market_product SET listed_at='2026-09-01' WHERE id='p2'");
        jdbc.update("UPDATE market_product SET source_label='external' WHERE id='p3'");
        jdbc.update("UPDATE market_valuation SET benchmark=9 WHERE product_id IN ('p1','p2','p3')");
        var assets = jdbc.queryForList("SELECT product_id,valued_at,nav FROM market_valuation ORDER BY product_id,valued_at");
        var positions = jdbc.queryForList("SELECT * FROM market_position ORDER BY code");
        var reports = jdbc.queryForList("SELECT * FROM market_report");
        demo.seed();
        demo.seed();
        assertEquals(original, service.detail("p1", "3m", "none").performance().points());
        assertEquals(expected, service.detail("p2", "3m", "none").performance().points()
                .stream().map(Performance.Point::benchmark).toList());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM market_valuation WHERE product_id='p3' AND benchmark<>9", Integer.class));
        assertEquals(assets, jdbc.queryForList("SELECT product_id,valued_at,nav FROM market_valuation ORDER BY product_id,valued_at"));
        assertEquals(positions, jdbc.queryForList("SELECT * FROM market_position ORDER BY code"));
        assertEquals(reports, jdbc.queryForList("SELECT * FROM market_report"));
    }

    @Test
    void moneyRemainsDecimalText() throws Exception {
        jdbc.update("UPDATE market_product SET minimum=100000000000000.01,daily_limit=100000000000000.02 WHERE id='p1'");
        mvc.perform(get("/api/market/p1").session(login("customer1")))
                .andExpect(jsonPath("$.data.product.minimum").value("100000000000000.01"))
                .andExpect(jsonPath("$.data.terms.dailyLimit").value("100000000000000.02"));
    }

    // 模拟联调。临时表仅在本次 MySQL 连接中可见，不安装或更改正式视图。
    @Test
    void publishedFixtureUsesOnlyApprovedVersionAndExactSnapshot() {
        var env = new MockEnvironment();
        env.setActiveProfiles("demo", "integration");
        var published = new MarketService(named, new MarketCatalog(named, env, java.util.Optional.empty()));
        try {
            jdbc.execute("""
                    CREATE TEMPORARY TABLE portfolio_public_product AS
                    SELECT 'published-42' AS id,code,name,product_type,risk,9 AS version,9 AS synced_version,
                           9 AS approved_version,status,materials_ready,sale_open,listed_at,effective_at,cash,
                           cash AS approved_cash,5 AS approved_fund_count,minimum,daily_limit,strategy,feature,
                           manager,hours,fee,warning,'fixture' AS source_label,benchmark_name,current_segment
                    FROM market_product WHERE id='p1'
                    """);
            jdbc.execute("""
                    CREATE TEMPORARY TABLE portfolio_public_target AS
                    SELECT 'published-42' AS product_id,9 AS version,code,name,category,weight,
                           code AS approved_code,weight AS approved_weight FROM market_target WHERE product_id='p1'
                    """);
            assertEquals(1, published.list("", "", 1, 5).total());
            var detail = published.detail("published-42", "3m", "none");
            assertEquals("published-42", detail.product().id());
            assertEquals(9, detail.product().version());
            assertEquals(5, detail.target().funds().size());
            assertNull(detail.report());
            assertTrue(detail.performance().points().isEmpty());
            assertThrows(ResponseStatusException.class, () -> published.detail("p1", "3m", "none"));
            jdbc.update("UPDATE portfolio_public_target SET weight=IF(code='010201',24,16) WHERE code IN ('010201','010202')");
            assertEquals(0, published.list("", "", 1, 5).total());
            assertEquals(404, assertThrows(ResponseStatusException.class,
                    () -> published.detail("published-42", "3m", "none")).getStatusCode().value());
            jdbc.update("UPDATE portfolio_public_target SET weight=approved_weight,version=8");
            assertEquals(0, published.list("", "", 1, 5).total());
            jdbc.update("UPDATE portfolio_public_target SET version=9");
            jdbc.update("UPDATE portfolio_public_product SET approved_version=8");
            assertEquals(0, published.list("", "", 1, 5).total());
            jdbc.update("UPDATE portfolio_public_product SET approved_version=9");
            jdbc.update("UPDATE portfolio_public_target SET code='010201' WHERE code='010202'");
            assertEquals(0, published.list("", "", 1, 5).total());
        } finally {
            jdbc.execute("DROP TEMPORARY TABLE IF EXISTS portfolio_public_target,portfolio_public_product");
        }
    }
}
