package edu.neu.portfolio.identity;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;
import java.util.HashSet;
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

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
class MySqlAuthenticationTest {
    private static final String PASSWORD = "PortfolioDemo26!";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        MySqlFoundationTest.mysql(properties);
    }

    @Test
    void authenticatesSixDistinctUsersAndEnforcesReviewMatrix() throws Exception {
        var users = Map.of("advisor1", "ADVISOR", "advisor2", "ADVISOR",
                "ops1", "OPS_REVIEWER", "committee1", "COMMITTEE_REVIEWER",
                "customer1", "CUSTOMER", "customer2", "CUSTOMER");
        var ids = new HashSet<String>();
        for (var entry : users.entrySet()) {
            var csrf = csrf(null);
            var result = login(csrf, entry.getKey(), PASSWORD, 200);
            var data = json.readTree(result.getResponse().getContentAsString()).path("data");
            assertEquals(entry.getKey(), data.path("username").asText());
            assertEquals(entry.getValue(), data.path("roles").get(0).asText());
            assertEquals(5, data.size());
            assertTrue(ids.add(data.path("id").asText()));
            var authenticated = (MockHttpSession) result.getRequest().getSession(false);
            mvc.perform(get("/api/auth/me").session(authenticated)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(data.path("id").asText()));
            var review = mvc.perform(get("/api/reviews/access").session(authenticated));
            switch (entry.getValue()) {
                case "OPS_REVIEWER" -> review.andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.stages.length()").value(1))
                        .andExpect(jsonPath("$.data.stages[0]").value("initial"));
                case "COMMITTEE_REVIEWER" -> review.andExpect(status().isOk())
                        .andExpect(jsonPath("$.data.stages.length()").value(1))
                        .andExpect(jsonPath("$.data.stages[0]").value("final"));
                default -> review.andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
            }
        }
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE password_hash NOT LIKE '{bcrypt}%'",
                Integer.class));
    }

    @Test
    @Transactional
    void rejectsBadCredentialsAndDisabledAccountsWithSameResponse() throws Exception {
        jdbc.update("UPDATE app_user SET enabled = FALSE WHERE username = 'advisor2'");
        var csrf = csrf(null);
        for (var attempt : Map.of("advisor1", "wrong", "missing-user", PASSWORD, "advisor2", PASSWORD).entrySet()) {
            var result = login(csrf, attempt.getKey(), attempt.getValue(), 401);
            assertEquals("BAD_CREDENTIALS", json.readTree(result.getResponse().getContentAsString())
                    .path("code").asText());
        }
        mvc.perform(get("/api/auth/me").session(csrf.session)).andExpect(status().isUnauthorized());
    }

    @Test
    void rotatesSessionAndTokenAndInvalidatesLogout() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        var anonymous = csrf(null);
        String oldId = anonymous.session.getId();
        mvc.perform(post("/api/auth/login").session(anonymous.session).header(anonymous.header, anonymous.token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("BAD_REQUEST"));
        var result = login(anonymous, "ops1", PASSWORD, 200);
        var session = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(session);
        assertNotEquals(oldId, session.getId());
        mvc.perform(post("/api/auth/logout").session(session).header(anonymous.header, anonymous.token))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
        mvc.perform(get("/api/missing").session(session)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        var current = csrf(session);
        mvc.perform(post("/api/auth/logout").session(session).header(current.header, current.token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
        assertTrue(session.isInvalid());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        var next = csrf(null);
        assertNotEquals(current.session, next.session);
        mvc.perform(post("/api/auth/login").session(next.session).header(current.header, current.token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("INVALID_CSRF"));
    }

    private record Csrf(MockHttpSession session, String header, String token) {}

    private Csrf csrf(MockHttpSession existing) throws Exception {
        var request = get("/api/auth/csrf");
        if (existing != null) request.session(existing);
        var response = mvc.perform(request).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store"))).andReturn();
        HttpSession session = response.getRequest().getSession(false);
        var data = json.readTree(response.getResponse().getContentAsString()).path("data");
        return new Csrf((MockHttpSession) session, data.path("headerName").asText(), data.path("token").asText());
    }

    private MvcResult login(Csrf csrf, String username, String password, int status) throws Exception {
        var body = json.writeValueAsString(Map.of("username", username, "password", password));
        return mvc.perform(post("/api/auth/login").session(csrf.session).header(csrf.header, csrf.token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is(status)).andReturn();
    }
}
