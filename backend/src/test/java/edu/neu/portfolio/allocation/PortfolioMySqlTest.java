package edu.neu.portfolio.allocation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.neu.portfolio.identity.CurrentUser;
import edu.neu.portfolio.identity.Role;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static edu.neu.portfolio.allocation.AllocationDtos.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
class PortfolioMySqlTest {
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
    @Autowired PortfolioService portfolios;

    @Test
    void savesReloadsAndProvidesConfigurationToOtherModules() throws Exception {
        var id = create("BALANCED", "BALANCED");
        mvc.perform(get(path(id) + "/funds").param("q", "010201").with(advisor("advisor1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
        mvc.perform(get(path(id) + "/funds").param("q", "短债").with(advisor("advisor1")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].code").value("010204"));
        var funds = List.of(new Allocation("010201", "15"), new Allocation("010202", "15.00"), new Allocation("010203", "15"));
        var saved = data(save(id, 1, funds), 200);
        assertEquals("55.00", saved.path("cashWeight").asText());
        assertEquals(2, saved.path("version").asInt());
        assertTrue(saved.path("validation").path("valid").asBoolean());
        assertEquals(saved, data(mvc.perform(get(path(id)).with(advisor("advisor1"))).andReturn(), 200));
        mvc.perform(get("/api/products/{id}", id).with(advisor("advisor1")))
                .andExpect(jsonPath("$.data.cashWeight").value("55.00"))
                .andExpect(jsonPath("$.data.funds.length()").value(3));
        assertTrue(portfolios.validateForSubmission(id, 2).valid());
        assertEquals(3, portfolios.readConfiguration(id, 2).funds().size());
    }

    @Test
    void invalidSavesAndStaleVersionsLeaveOriginalConfigurationUntouched() throws Exception {
        var id = create("BALANCED", "BALANCED");
        var saved = data(save(id, 1, List.of(new Allocation("010201", "15"))), 200);
        for (var funds : List.of(
                List.of(new Allocation("010201", "70"), new Allocation("010202", "40")),
                List.of(new Allocation("010201", "15"), new Allocation("010201", "15")),
                List.of(new Allocation("010201", "-1")),
                List.of(new Allocation("010201", "0")),
                List.of(new Allocation("010201", "1.001")),
                List.of(new Allocation("999999", "15")))) {
            var rejected = save(id, 2, funds);
            assertEquals(400, rejected.getResponse().getStatus());
            assertEquals("INVALID_ALLOCATION", json.readTree(rejected.getResponse().getContentAsString()).path("code").asText());
            assertEquals(saved, data(mvc.perform(get(path(id)).with(advisor("advisor1"))).andReturn(), 200));
        }
        assertEquals(409, save(id, 1, List.of(new Allocation("010201", "50"))).getResponse().getStatus());
        assertEquals(saved, data(mvc.perform(get(path(id)).with(advisor("advisor1"))).andReturn(), 200));
        mvc.perform(put(path(id)).with(advisor("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":2,\"funds\":[null]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void checksRolesOwnershipCsrfAndProductStatus() throws Exception {
        var id = create("BALANCED", "BALANCED");
        mvc.perform(get(path(id))).andExpect(status().isUnauthorized());
        mvc.perform(get(path(id)).with(user("customer").authorities(new SimpleGrantedAuthority("market:read"))))
                .andExpect(status().isForbidden());
        for (String endpoint : List.of(path(id), path(id) + "/funds")) {
            mvc.perform(get(endpoint).with(advisor("advisor2"))).andExpect(status().isNotFound());
        }
        mvc.perform(put(path(id)).with(advisor("advisor2")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new Request(1, List.of(), "")))).andExpect(status().isNotFound());
        mvc.perform(put(path(id)).with(advisor("advisor1")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new Request(1, List.of(), "")))).andExpect(status().isForbidden());
        for (String state : List.of("PENDING_INITIAL", "PENDING_FINAL", "LISTED", "DELISTED")) {
            jdbc.update("UPDATE portfolio_product SET status = ? WHERE id = ?", state, id);
            assertEquals(409, save(id, 1, List.of(new Allocation("010201", "15"))).getResponse().getStatus());
            assertFalse(data(mvc.perform(get(path(id)).with(advisor("advisor1"))).andReturn(), 200).path("editable").asBoolean());
        }
        jdbc.update("UPDATE portfolio_product SET status = 'REJECTED' WHERE id = ?", id);
        assertEquals(200, save(id, 1, List.of(new Allocation("010201", "15"))).getResponse().getStatus());
    }

    @Test
    void rechecksFundAdmissionAndRuleChangesAndDistinguishesDraftFromSubmission() throws Exception {
        var id = create("INCOME", "STABLE");
        var allowed = data(mvc.perform(get(path(id) + "/funds").with(advisor("advisor1"))).andReturn(), 200);
        assertEquals(3, allowed.size());
        assertEquals(400, save(id, 1, List.of(new Allocation("010201", "15"))).getResponse().getStatus());
        data(save(id, 1, List.of(new Allocation("010203", "15"))), 200);
        jdbc.update("UPDATE fund_pool SET enabled = FALSE WHERE code = '010203'");
        assertThrows(AllocationException.class, () -> portfolios.validateForSubmission(id, 2));
        assertEquals(400, save(id, 2, List.of(new Allocation("010203", "20"))).getResponse().getStatus());
        jdbc.update("UPDATE fund_pool SET enabled = TRUE WHERE code = '010203'");
        jdbc.update("UPDATE portfolio_allocation_rule SET max_cash = 30 WHERE scope = 'FEATURE' AND code = 'STABLE'");
        var validation = portfolios.readConfiguration(id, 2).validation();
        assertTrue(validation.errors().stream().anyMatch(problem -> problem.code().equals("CASH_RANGE")));
        assertEquals(400, save(id, 2, List.of(new Allocation("010203", "15"))).getResponse().getStatus());
        assertEquals("85.00", jdbc.queryForObject("SELECT cash_weight FROM portfolio_product_config WHERE product_id = ?", String.class, id));
        var empty = data(save(id, 2, List.of()), 200);
        assertEquals("100.00", empty.path("cashWeight").asText());
        assertFalse(empty.path("validation").path("valid").asBoolean());
    }

    @Test
    void savesConcentrationNoteAndValidationEndpointDoesNotSubmitOrPersistInputs() throws Exception {
        var id = create("BALANCED", "BALANCED");
        var funds = List.of(new Allocation("010204", "21"));
        var saved = data(save(id, 1, funds), 200);
        assertFalse(saved.path("validation").path("valid").asBoolean());
        mvc.perform(post(path(id) + "/validate").with(advisor("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new Request(2, funds, "按策略配置短债"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.valid").value(true))
                .andExpect(jsonPath("$.data.warnings[0].code").value("CONCENTRATION_WARNING"));
        assertEquals("", jdbc.queryForObject("SELECT concentration_note FROM portfolio_product_config WHERE product_id = ?", String.class, id));
        assertEquals("DRAFT", jdbc.queryForObject("SELECT status FROM portfolio_product WHERE id = ?", String.class, id));
        var updated = data(mvc.perform(put(path(id)).with(advisor("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new Request(2, funds, "按策略配置短债"))))
                .andReturn(), 200);
        assertEquals("按策略配置短债", updated.path("concentrationNote").asText());
        assertTrue(portfolios.validateForSubmission(id, 3).valid());
    }

    @Test
    void importedConfigurationUsesSameSaveServiceAndSourceStaysUnchanged() throws Exception {
        var imported = data(mvc.perform(post("/api/products/import").with(advisor("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"sourceType\":\"STRATEGY\",\"sourceCode\":\"BALANCED\"}")).andReturn(), 200);
        var id = imported.path("id").asText();
        assertEquals(5, imported.path("funds").size());
        assertEquals("5.00", imported.path("cashWeight").asText());
        data(save(id, 1, List.of(new Allocation("010201", "15"))), 200);
        mvc.perform(get("/api/products/catalog").with(advisor("advisor1")))
                .andExpect(jsonPath("$.data.importSources[0].cashWeight").value("5.00"))
                .andExpect(jsonPath("$.data.importSources[0].funds.length()").value(5));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void concurrentSavesOfOneVersionOnlyCommitOnce() throws Exception {
        var id = create("BALANCED", "BALANCED");
        var owner = owner("advisor1");
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var futures = List.of("15", "25").stream().map(weight -> CompletableFuture.supplyAsync(() -> {
                try {
                    assertTrue(start.await(5, TimeUnit.SECONDS));
                    portfolios.save(id, owner, new Request(1, List.of(new Allocation("010201", weight)), ""));
                    return 200;
                } catch (AllocationException error) { return error.status; }
                catch (InterruptedException error) { throw new RuntimeException(error); }
            }, executor)).toList();
            start.countDown();
            var statuses = futures.stream().map(future -> future.orTimeout(10, TimeUnit.SECONDS).join()).sorted().toList();
            assertEquals(List.of(200, 409), statuses);
            assertEquals(2, jdbc.queryForObject("SELECT version FROM portfolio_product WHERE id = ?", Integer.class, id));
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM portfolio_product_config_fund WHERE product_id = ?", Integer.class, id));
            var cash = jdbc.queryForObject("SELECT cash_weight FROM portfolio_product_config WHERE product_id = ?", String.class, id);
            assertTrue(List.of("85.00", "75.00").contains(cash));
        } finally {
            executor.shutdownNow();
            jdbc.update("DELETE FROM portfolio_product WHERE id = ?", id);
        }
    }

    private String create(String strategy, String feature) throws Exception {
        return data(mvc.perform(post("/api/products").with(advisor("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                        "name", "基金配置测试组合", "riskLevel", "R3", "strategyCode", strategy, "featureCode", feature))))
                .andReturn(), 200).path("id").asText();
    }
    private MvcResult save(String id, int version, List<Allocation> funds) throws Exception {
        return mvc.perform(put(path(id)).with(advisor("advisor1")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new Request(version, funds, "")))).andReturn();
    }
    private JsonNode data(MvcResult result, int expected) throws Exception {
        assertEquals(expected, result.getResponse().getStatus(), result.getResponse().getContentAsString());
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }
    private String owner(String username) { return jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", String.class, username); }
    private RequestPostProcessor advisor(String username) {
        var principal = new CurrentUser(owner(username), username, username, List.of(Role.ADVISOR), List.of("product:edit", "portfolio:edit"));
        return authentication(new UsernamePasswordAuthenticationToken(principal, "", List.of(
                new SimpleGrantedAuthority("product:edit"), new SimpleGrantedAuthority("portfolio:edit"))));
    }
    private static String path(String id) { return "/api/portfolio/products/" + id; }
}
