package edu.neu.portfolio.product;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
@Transactional
class ProductDraftMySqlTest {
    private static final String PASSWORD = "PortfolioDemo26!";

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

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @Test
    void createsSavesReloadsAndVersionsOwnDraft() throws Exception {
        var advisor = login("advisor1");
        assertEquals(400, create(advisor, "一二三", "R3", "BALANCED", "BALANCED")
                .getResponse().getStatus());
        assertEquals(400, create(advisor, "无效策略组合", "R3", "NOPE", "BALANCED")
                .getResponse().getStatus());
        assertEquals(400, create(advisor, "无效模板组合", "R3", "BALANCED", "NOPE")
                .getResponse().getStatus());

        var created = data(create(advisor, "  稳健测试组合  ", "R3", "BALANCED", "BALANCED"), 200);
        var id = created.path("id").asText();
        assertFalse(id.isBlank());
        assertTrue(created.path("code").asText().matches("CP[A-Z0-9]{10}"));
        assertEquals("稳健测试组合", created.path("name").asText());
        assertEquals("R3", created.path("riskLevel").asText());
        assertEquals("DRAFT", created.path("status").asText());
        assertEquals(1, created.path("version").asInt());
        assertEquals("远山均衡策略", created.path("strategyName").asText());
        assertEquals("均衡配置模板", created.path("featureName").asText());
        assertEquals("100.00", created.path("cashWeight").asText());
        assertTrue(created.path("funds").isEmpty());
        assertTrue(created.path("importSourceType").isNull());

        var reloaded = data(mvc.perform(get("/api/products/{id}", id).session(advisor.session()))
                .andReturn(), 200);
        assertEquals(created, reloaded);

        var updated = data(update(advisor, id, "成长测试组合", "R4", "YUNFAN", "AGGRESSIVE", 1), 200);
        assertEquals("成长测试组合", updated.path("name").asText());
        assertEquals("R4", updated.path("riskLevel").asText());
        assertEquals("YUNFAN", updated.path("strategyCode").asText());
        assertEquals(2, updated.path("version").asInt());

        var stale = update(advisor, id, "旧版本覆盖", "R2", "INCOME", "STABLE", 1);
        assertEquals(409, stale.getResponse().getStatus());
        assertEquals("CONFLICT", code(stale));
        var afterStale = data(mvc.perform(get("/api/products/{id}", id).session(advisor.session()))
                .andReturn(), 200);
        assertEquals("成长测试组合", afterStale.path("name").asText());
        assertEquals(2, afterStale.path("version").asInt());

        var list = data(mvc.perform(get("/api/products").session(advisor.session())).andReturn(), 200);
        assertTrue(containsId(list, id));
    }

    @Test
    void isolatesAdvisorsAndLocksSubmittedOrListedDrafts() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isUnauthorized());
        var customer = login("customer1");
        assertEquals(403, mvc.perform(get("/api/products").session(customer.session()))
                .andReturn().getResponse().getStatus());

        var advisor1 = login("advisor1");
        var advisor2 = login("advisor2");
        var id = data(create(advisor1, "权限测试组合", "R3", "BALANCED", "BALANCED"), 200)
                .path("id").asText();
        assertEquals(404, mvc.perform(get("/api/products/{id}", id).session(advisor2.session()))
                .andReturn().getResponse().getStatus());
        assertEquals(404, update(advisor2, id, "越权修改组合", "R4", "YUNFAN", "AGGRESSIVE", 1)
                .getResponse().getStatus());
        var otherList = data(mvc.perform(get("/api/products").session(advisor2.session()))
                .andReturn(), 200);
        assertFalse(containsId(otherList, id));

        jdbc.update("UPDATE portfolio_product SET status = 'PENDING_INITIAL' WHERE id = ?", id);
        assertEquals(409, update(advisor1, id, "待审修改组合", "R2", "INCOME", "STABLE", 1)
                .getResponse().getStatus());
        assertEquals("PENDING_INITIAL", jdbc.queryForObject(
                "SELECT status FROM portfolio_product WHERE id = ?", String.class, id));
        assertEquals("权限测试组合", jdbc.queryForObject(
                "SELECT name FROM portfolio_product WHERE id = ?", String.class, id));

        jdbc.update("UPDATE portfolio_product SET status = 'LISTED' WHERE id = ?", id);
        assertEquals(409, update(advisor1, id, "上架修改组合", "R2", "INCOME", "STABLE", 1)
                .getResponse().getStatus());

        jdbc.update("UPDATE portfolio_product SET status = 'REJECTED' WHERE id = ?", id);
        var revised = data(update(advisor1, id, "驳回以后组合", "R2", "INCOME", "STABLE", 1), 200);
        assertEquals("驳回以后组合", revised.path("name").asText());
        assertEquals("REJECTED", revised.path("status").asText());
        assertEquals(2, revised.path("version").asInt());
    }

    @Test
    void importsCopySourceAndRemainIndependent() throws Exception {
        var advisor = login("advisor1");
        var catalog = data(mvc.perform(get("/api/products/catalog").session(advisor.session()))
                .andReturn(), 200);
        assertEquals(5, catalog.path("funds").size());
        assertEquals(4, catalog.path("strategies").size());
        assertEquals(3, catalog.path("features").size());
        assertEquals(6, catalog.path("importSources").size());

        var balanced = data(importDraft(advisor, "STRATEGY", "BALANCED"), 200);
        var balancedId = balanced.path("id").asText();
        assertEquals("远山均衡策略", balanced.path("name").asText());
        assertEquals("R3", balanced.path("riskLevel").asText());
        assertEquals("BALANCED", balanced.path("strategyCode").asText());
        assertEquals("BALANCED", balanced.path("featureCode").asText());
        assertEquals("STRATEGY", balanced.path("importSourceType").asText());
        assertEquals("BALANCED", balanced.path("importSourceCode").asText());
        assertEquals("5.00", balanced.path("cashWeight").asText());
        assertEquals(5, balanced.path("funds").size());
        var firstFund = balanced.path("funds").get(0);
        assertEquals("010201", firstFund.path("code").asText());
        assertEquals("远山宽基指数", firstFund.path("name").asText());
        assertEquals("权益类", firstFund.path("category").asText());
        assertEquals("25.00", firstFund.path("weight").asText());

        data(update(advisor, balancedId, "修改后的导入组合", "R4", "YUNFAN", "AGGRESSIVE", 1), 200);

        var again = data(importDraft(advisor, "STRATEGY", "BALANCED"), 200);
        assertNotEquals(balancedId, again.path("id").asText());
        assertEquals("远山均衡策略", again.path("name").asText());
        assertEquals("R3", again.path("riskLevel").asText());
        assertEquals("BALANCED", again.path("strategyCode").asText());
        assertEquals("BALANCED", again.path("featureCode").asText());
        assertEquals("5.00", again.path("cashWeight").asText());
        assertEquals("25.00", again.path("funds").get(0).path("weight").asText());

        var catalogAfter = data(mvc.perform(get("/api/products/catalog").session(advisor.session()))
                .andReturn(), 200);
        var sourceAfter = findImport(catalogAfter, "STRATEGY", "BALANCED");
        assertEquals("远山均衡策略", sourceAfter.path("name").asText());
        assertEquals("25.00", sourceAfter.path("funds").get(0).path("weight").asText());

        var income = data(importDraft(advisor, "STRATEGY", "INCOME"), 200);
        assertEquals(3, income.path("funds").size());
        assertEquals(List.of("010203", "010204", "010205"), codes(income.path("funds")));
        assertEquals("5.00", income.path("cashWeight").asText());

        var fof = data(importDraft(advisor, "FOF", "FOF_DIVIDEND"), 200);
        assertEquals("长风红利FOF", fof.path("name").asText());
        assertEquals("DIVIDEND", fof.path("strategyCode").asText());
        assertEquals("BALANCED", fof.path("featureCode").asText());
        assertEquals("FOF", fof.path("importSourceType").asText());
        assertEquals("FOF_DIVIDEND", fof.path("importSourceCode").asText());
        assertEquals(5, fof.path("funds").size());
        assertEquals("5.00", fof.path("cashWeight").asText());

        var invalid = importDraft(advisor, "FOF", "MISSING");
        assertEquals(400, invalid.getResponse().getStatus());
        assertEquals("BAD_REQUEST", code(invalid));
    }

    private record Session(MockHttpSession session, String header, String token) {}

    private Session login(String username) throws Exception {
        var csrf = csrf(null);
        var credentials = json.writeValueAsString(Map.of("username", username, "password", PASSWORD));
        var result = mvc.perform(post("/api/auth/login").session(csrf.session())
                        .header(csrf.header(), csrf.token())
                        .contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        var renewed = csrf(session);
        return new Session(session, renewed.header(), renewed.token());
    }

    private Session csrf(MockHttpSession existing) throws Exception {
        var request = get("/api/auth/csrf");
        if (existing != null) request.session(existing);
        var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        var data = json.readTree(result.getResponse().getContentAsString()).path("data");
        return new Session(session, data.path("headerName").asText(), data.path("token").asText());
    }

    private MvcResult create(Session session, String name, String riskLevel,
                             String strategyCode, String featureCode) throws Exception {
        var body = json.writeValueAsString(Map.of("name", name, "riskLevel", riskLevel,
                "strategyCode", strategyCode, "featureCode", featureCode));
        return mvc.perform(post("/api/products").session(session.session())
                        .header(session.header(), session.token())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    private MvcResult update(Session session, String id, String name, String riskLevel,
                             String strategyCode, String featureCode, int version) throws Exception {
        var body = json.writeValueAsString(Map.of("name", name, "riskLevel", riskLevel,
                "strategyCode", strategyCode, "featureCode", featureCode, "version", version));
        return mvc.perform(put("/api/products/{id}", id).session(session.session())
                        .header(session.header(), session.token())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    private MvcResult importDraft(Session session, String type, String sourceCode) throws Exception {
        var body = json.writeValueAsString(Map.of("sourceType", type, "sourceCode", sourceCode));
        return mvc.perform(post("/api/products/import").session(session.session())
                        .header(session.header(), session.token())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
    }

    private JsonNode data(MvcResult result, int expectedStatus) throws Exception {
        var body = result.getResponse().getContentAsString();
        assertEquals(expectedStatus, result.getResponse().getStatus(),
                "Unexpected HTTP status; body=" + body);
        return json.readTree(body).path("data");
    }

    private String code(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString()).path("code").asText();
    }

    private static boolean containsId(JsonNode rows, String id) {
        for (var row : rows) if (row.path("id").asText().equals(id)) return true;
        return false;
    }

    private static List<String> codes(JsonNode rows) {
        var result = new ArrayList<String>();
        for (var row : rows) result.add(row.path("code").asText());
        return result;
    }

    private static JsonNode findImport(JsonNode catalog, String type, String code) {
        for (var row : catalog.path("importSources")) {
            if (row.path("type").asText().equals(type) && row.path("code").asText().equals(code)) {
                return row;
            }
        }
        throw new AssertionError("Missing import source " + type + ":" + code);
    }
}
