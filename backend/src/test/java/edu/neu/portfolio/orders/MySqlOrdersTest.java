package edu.neu.portfolio.orders;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
class MySqlOrdersTest {
    private static final String PASSWORD = "PortfolioDemo26!";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        var url = System.getenv("TEST_MYSQL_URL");
        if (url == null || !url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) {
            throw new IllegalArgumentException("Use a dedicated MySQL schema ending in _test");
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("TEST_MYSQL_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("TEST_MYSQL_PASSWORD"));
    }

    @BeforeEach
    @AfterEach
    void cleanOrders() {
        jdbc.update("""
                DELETE FROM sign_order
                WHERE customer_id IN (SELECT id FROM app_user WHERE username IN ('customer1', 'customer2'))
                """);
    }

    @Test
    void customer1CanCheckSignReplayAndCannotDuplicate() throws Exception {
        var auth = login("customer1");
        mvc.perform(get("/api/orders/products").session(auth.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(6))
                .andExpect(jsonPath("$.data[0].productId").value("P1001"));
        mvc.perform(get("/api/orders/suitability-checks").session(auth.session())
                        .param("productId", "P1001").param("versionId", "v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(true))
                .andExpect(jsonPath("$.data.suitabilityResult").value("MATCH"))
                .andExpect(jsonPath("$.data.requiredConfirmations[0].code").value("MATCH_CONFIRMATION"));

        var key = UUID.randomUUID().toString();
        mvc.perform(post("/api/orders").session(auth.session())
                        .header(auth.csrfHeader(), auth.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "productId", "P1001", "versionId", "v1",
                                "idempotencyKey", key, "confirmedCodes", List.of()))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFIRMATION_REQUIRED"));

        var request = Map.of(
                "productId", "P1001", "versionId", "v1",
                "idempotencyKey", key, "confirmedCodes", List.of("MATCH_CONFIRMATION"));
        var created = postJson(auth, request, 200);
        var id = created.path("data").path("id").asText();
        assertFalse(id.isBlank());
        assertEquals("ACCEPTED", created.path("data").path("status").asText());
        assertFalse(created.path("data").path("receiptCode").asText().isBlank());
        assertEquals("MATCH_CONFIRMATION",
                created.path("data").path("confirmations").get(0).path("code").asText());

        var replayed = postJson(auth, request, 200);
        assertEquals(id, replayed.path("data").path("id").asText());

        var otherKey = Map.of(
                "productId", "P1001", "versionId", "v1",
                "idempotencyKey", UUID.randomUUID().toString(),
                "confirmedCodes", List.of("MATCH_CONFIRMATION"));
        mvc.perform(post("/api/orders").session(auth.session())
                        .header(auth.csrfHeader(), auth.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(otherKey)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_SIGN_ORDER"));

        var records = getJson(auth, "/api/orders");
        assertEquals(1, records.path("data").size());
        assertEquals(id, records.path("data").get(0).path("id").asText());
    }

    @Test
    void blocksMismatchMissingOtcAndStaleVersion() throws Exception {
        var auth = login("customer1");
        mvc.perform(get("/api/orders/suitability-checks").session(auth.session())
                        .param("productId", "P1003").param("versionId", "v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(false))
                .andExpect(jsonPath("$.data.suitabilityResult").value("BLOCKED"))
                .andExpect(jsonPath("$.data.blockingReasons[0]").value(containsString("风险等级不匹配")));

        var blocked = Map.of(
                "productId", "P1003", "versionId", "v1",
                "idempotencyKey", UUID.randomUUID().toString(), "confirmedCodes", List.of());
        mvc.perform(post("/api/orders").session(auth.session())
                        .header(auth.csrfHeader(), auth.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(blocked)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUITABILITY_BLOCKED"));

        mvc.perform(get("/api/orders/suitability-checks").session(auth.session())
                        .param("productId", "P1001").param("versionId", "v0"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_VERSION_INVALID"));

        var stale = Map.of(
                "productId", "P1001", "versionId", "v0",
                "idempotencyKey", UUID.randomUUID().toString(),
                "confirmedCodes", List.of("MATCH_CONFIRMATION"));
        mvc.perform(post("/api/orders").session(auth.session())
                        .header(auth.csrfHeader(), auth.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(stale)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PRODUCT_VERSION_INVALID"));

        var customer2 = login("customer2");
        mvc.perform(get("/api/orders/suitability-checks").session(customer2.session())
                        .param("productId", "P1001").param("versionId", "v1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligible").value(false))
                .andExpect(jsonPath("$.data.otcEnabled").value(false))
                .andExpect(jsonPath("$.data.blockingReasons[0]").value(containsString("OTC 权限未开通")));
    }

    @Test
    void customerOnlySeesOwnRecordsAndOtherRolesAreForbidden() throws Exception {
        var owner = login("customer1");
        var created = postJson(owner, Map.of(
                "productId", "P1001", "versionId", "v1",
                "idempotencyKey", UUID.randomUUID().toString(),
                "confirmedCodes", List.of("MATCH_CONFIRMATION")), 200);
        var orderId = created.path("data").path("id").asText();

        var other = login("customer2");
        mvc.perform(get("/api/orders").session(other.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get("/api/orders/{id}", orderId).session(other.session()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        mvc.perform(get("/api/orders/{id}", orderId).session(owner.session()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(orderId));

        var advisor = login("advisor1");
        mvc.perform(get("/api/orders").session(advisor.session()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    private record Csrf(MockHttpSession session, String header, String token) {
    }

    private record Auth(MockHttpSession session, String csrfHeader, String csrfToken) {
    }

    private Csrf csrf(MockHttpSession existing) throws Exception {
        var request = get("/api/auth/csrf");
        if (existing != null) {
            request.session(existing);
        }
        var response = mvc.perform(request).andExpect(status().isOk()).andReturn();
        HttpSession session = response.getRequest().getSession(false);
        var data = json.readTree(response.getResponse().getContentAsString()).path("data");
        return new Csrf((MockHttpSession) session,
                data.path("headerName").asText(), data.path("token").asText());
    }

    private Auth login(String username) throws Exception {
        var anonymous = csrf(null);
        MvcResult result = mvc.perform(post("/api/auth/login")
                        .session(anonymous.session())
                        .header(anonymous.header(), anonymous.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "username", username, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        var session = (MockHttpSession) result.getRequest().getSession(false);
        var fresh = csrf(session);
        return new Auth(session, fresh.header(), fresh.token());
    }

    private JsonNode postJson(Auth auth, Object body, int status) throws Exception {
        var result = mvc.perform(post("/api/orders")
                        .session(auth.session())
                        .header(auth.csrfHeader(), auth.csrfToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().is(status))
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode getJson(Auth auth, String path) throws Exception {
        var result = mvc.perform(get(path).session(auth.session()))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }
}
