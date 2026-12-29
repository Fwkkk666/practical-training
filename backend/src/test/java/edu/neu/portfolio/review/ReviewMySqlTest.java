package edu.neu.portfolio.review;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.neu.portfolio.identity.CurrentUser;
import edu.neu.portfolio.identity.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("demo")
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "TEST_MYSQL_URL", matches = "jdbc:mysql:.*")
class ReviewMySqlTest {
    private static boolean syncAvailable = true;

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        var url = System.getenv("TEST_MYSQL_URL");
        if (!url.matches("jdbc:mysql://[^/]+/[a-zA-Z0-9_]+_test(?:\\?.*)?")) {
            throw new IllegalArgumentException("Use a dedicated MySQL schema ending in _test");
        }
        properties.add("spring.datasource.url", () -> url);
        properties.add("spring.datasource.username", () -> System.getenv("TEST_MYSQL_USER"));
        properties.add("spring.datasource.password", () -> System.getenv("TEST_MYSQL_PASSWORD"));
        properties.add("review.sync-available", () -> syncAvailable);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired PublishedProducts published;
    @Autowired(required = false) MarketListingProjection market;

    private static final Map<String, String> MATERIALS = Map.of(
            "feature", "股债均衡配置", "strategy", "通过指数基金分散配置",
            "warning", "净值可能波动", "manager", "模拟组合管理团队", "rationale", "按风险敞口和期限申报");
    private static final Map<String, Object> APPROVE = Map.of("decision", "APPROVE", "version", 2);
    private static final Map<String, Object> FINAL = Map.of("version", 3, "decision", "APPROVE", "riskLevel", "R3");

    @Test
    void suitabilityFollowsTheSubmittedTemplateAcrossRoundsAndPublishedQueries() throws Exception {
        var id = draft();
        var records = "/api/products/" + id + "/reviews";
        var review = "/api/reviews/" + id;
        var listings = "/api/market/listings";
        var first = write(records, "advisor1", Map.of("version", 1, "materials", MATERIALS,
                "investmentHorizon", "SHORT", "dualRecordingRequired", true, "caRequired", false), 200);
        assertRequirements(first.at("/rounds/0/snapshot"), "MEDIUM", false, true);
        write(review + "/initial", "ops1", Map.of("version", 2, "decision", "REJECT", "reason", "调整模板"), 200);
        update("/api/products/" + id, Map.of("name", "调整后的均衡组合", "strategyCode", "BALANCED",
                "featureCode", "AGGRESSIVE", "riskLevel", "R3", "version", 3), 200);
        var second = submit(id, 4);
        assertRequirements(second.at("/rounds/0/snapshot"), "MEDIUM", false, true);
        assertRequirements(second.at("/rounds/1/snapshot"), "LONG", true, true);
        write(review + "/initial", "ops1", Map.of("version", 5, "decision", "APPROVE"), 200);
        write(review + "/final", "committee1",
                Map.of("version", 6, "decision", "APPROVE", "riskLevel", "R3"), 200);
        var visible = read(listings + "/" + id + "?version=7", "customer1", 200);
        assertRequirements(visible, "LONG", true, true);
        assertTrue(read(listings, "customer1", 200).findParents("productId").contains(visible));
        assertRequirements(json.valueToTree(published.requireCurrent(id, 7)), "LONG", true, true);
    }

    @Test
    void historicalListingsKeepUnknownRequirementsInsteadOfInheritingTodaysTemplate() throws Exception {
        var id = pendingFinal();
        write("/api/reviews/" + id + "/final", "committee1", FINAL, 200);
        jdbc.update("""
                UPDATE review_round
                   SET snapshot = JSON_REMOVE(snapshot, '$.investmentHorizon', '$.dualRecordingRequired', '$.caRequired')
                 WHERE product_id = ?
                """, id);
        var legacy = read("/api/products/" + id + "/reviews", "advisor1", 200).at("/rounds/0/snapshot");
        var visible = read("/api/market/listings/" + id, "customer1", 200);
        for (var key : List.of("investmentHorizon", "dualRecordingRequired", "caRequired")) {
            assertTrue(legacy.path(key).isNull(), key);
            assertTrue(visible.path(key).isNull(), key);
        }
        assertEquals("BALANCED", visible.path("featureCode").asText());
    }

    private void assertRequirements(JsonNode data, String horizon, boolean recording, boolean ca) {
        assertEquals(horizon, data.path("investmentHorizon").textValue());
        assertEquals(json.valueToTree(recording), data.path("dualRecordingRequired"));
        assertEquals(json.valueToTree(ca), data.path("caRequired"));
    }

    @Test
    void rejectionEditResubmissionAndTwoApprovalsPreserveBothSnapshots() throws Exception {
        var id = draft();
        var product = "/api/products/" + id;
        var records = product + "/reviews";
        var review = "/api/reviews/" + id;
        var listing = "/api/market/listings/" + id;
        read(listing, "customer1", 404);
        var first = submit(id, 1);
        assertEquals("PENDING_INITIAL", first.path("status").asText());
        assertEquals(2, first.path("version").asInt());
        var original = first.at("/rounds/0/snapshot");
        assertEquals("远山均衡策略", original.path("name").asText());
        assertEquals("5.00", original.path("cashWeight").asText());
        assertTrue(contains(read("/api/reviews", "ops1", 200), id));
        assertFalse(contains(read("/api/reviews", "committee1", 200), id));
        read(review, "committee1", 404);
        read(listing, "customer1", 404);
        edit(id, 2, 409);
        allocate(id, 2, 409);
        write(review + "/initial", "ops1", Map.of("version", 2, "decision", "REJECT", "reason", " 　"), 400);
        var returned = write(review + "/initial", "ops1",
                Map.of("version", 2, "decision", "REJECT", "reason", " 请降低权益比例 "), 200);
        assertEquals("REJECTED", returned.path("status").asText());
        assertEquals("请降低权益比例", read(records, "advisor1", 200).at("/rounds/0/initial/reason").asText());
        read(listing, "customer1", 404);
        edit(id, 3, 200);
        allocate(id, 4, 200);
        assertEquals(original, read(review, "ops1", 200).at("/rounds/0/snapshot"));
        write(records, "advisor1", submission(3), 409);
        var second = submit(id, 5);
        assertEquals("PENDING_INITIAL", second.path("status").asText());
        assertEquals(2, second.path("rounds").size());
        write(review + "/initial", "ops1", APPROVE, 409);
        var advanced = write(review + "/initial", "ops1", Map.of("version", 6, "decision", "APPROVE"), 200);
        assertEquals("PENDING_FINAL", advanced.path("status").asText());
        assertTrue(contains(read("/api/reviews", "committee1", 200), id));
        read(listing, "customer1", 404);
        var listed = write(review + "/final", "committee1",
                Map.of("version", 7, "decision", "APPROVE", "riskLevel", "R3"), 200);
        assertEquals("LISTED", listed.path("status").asText());
        assertEquals(8, listed.path("version").asInt());
        assertTrue(listed.at("/listing/publishedAt").isTextual());
        var rounds = read(records, "advisor1", 200).path("rounds");
        assertEquals(2, rounds.size());
        assertEquals(original, rounds.at("/0/snapshot"));
        assertEquals("REJECT", rounds.at("/0/initial/decision").asText());
        assertEquals("APPROVE", rounds.at("/1/initial/decision").asText());
        assertEquals("APPROVE", rounds.at("/1/finalReview/decision").asText());
        assertEquals(5, rounds.at("/1/submittedVersion").asInt());
        assertEquals(original.path("code"), rounds.at("/1/snapshot/code"));
        var visible = read(listing + "?version=8", "customer1", 200);
        assertEquals("调整后的均衡组合", visible.path("name").asText());
        assertEquals("85.00", visible.path("cashWeight").asText());
        assertEquals("15.00", visible.at("/funds/0/weight").asText());
        assertEquals(8, visible.path("version").asInt());
        assertFalse(visible.toString().contains("请降低权益比例"));
        assertFalse(visible.toString().contains("按风险敞口"));
        assertFalse(visible.has("concentrationNote"));
        assertFalse(visible.has("submittedBy"));
        if (market != null) {
            var detail = read("/api/market/" + id, "customer2", 200);
            assertEquals(8, detail.at("/product/version").asInt());
            assertEquals("85.00", detail.at("/target/cash").asText());
            assertEquals("15.00", detail.at("/target/funds/0/weight").asText());
            assertFalse(detail.toString().contains("内部说明"));
        }
        read(listing + "?version=5", "customer2", 404);
        edit(id, 8, 409);
        allocate(id, 8, 409);
        write(records, "advisor1", submission(8), 409);
    }

    @Test
    void aLegacyListedStatusWithoutApprovalDoesNotCreateAPublication() throws Exception {
        var id = draft();
        jdbc.update("UPDATE portfolio_product SET status = 'LISTED' WHERE id = ?", id);
        var history = read("/api/products/" + id + "/reviews", "advisor1", 200);
        assertEquals(0, history.path("rounds").size());
        assertTrue(history.path("listing").isNull());
        assertFalse(contains(read("/api/reviews", "ops1", 200), id));
        read("/api/market/listings/" + id, "customer1", 404);
    }

    @Test
    void validatesSavedConfigurationAndMaterialsWithoutAdvancingInvalidDrafts() throws Exception {
        var id = draft();
        var path = "/api/products/" + id + "/reviews";
        write(path, "advisor1", Map.of("version", 1, "materials", Map.of()), 400);
        mvc.perform(put("/api/portfolio/products/{id}", id).with(as("advisor1")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1,\"funds\":[]}"))
                .andExpect(status().isOk());
        var response = write(path, "advisor1", submission(2), 400);
        assertEquals("FUND_COUNT", response.at("/errors/0/code").asText());
        var state = read(path, "advisor1", 200);
        assertEquals("DRAFT", state.path("status").asText());
        assertEquals(2, state.path("version").asInt());
        assertEquals(0, state.path("rounds").size());
    }

    @Test
    void enforcesOwnershipPermissionsCsrfAndThreeDistinctPeopleEvenWithMultipleGrants() throws Exception {
        var id = draft();
        var path = "/api/products/" + id + "/reviews";
        var review = "/api/reviews/" + id;
        mvc.perform(get("/api/reviews")).andExpect(status().isUnauthorized());
        read(review, "customer1", 403);
        read(path, "advisor2", 404);
        write(path, "advisor2", submission(1), 404);
        write(path, "ops1", submission(1), 403);
        mvc.perform(post(path).with(as("advisor1")).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(submission(1)))).andExpect(status().isForbidden());
        submit(id, 1);
        write(review + "/initial", "committee1", APPROVE, 403);
        write(review + "/initial", "advisor1", APPROVE, 403);
        write(review + "/initial", actor("advisor1", Role.OPS_REVIEWER), APPROVE, 403);
        write(review + "/initial", "ops1", APPROVE, 200);
        write(review + "/final", "ops1", FINAL, 403);
        write(review + "/final", actor("ops1", Role.COMMITTEE_REVIEWER), FINAL, 403);
        write(review + "/final", actor("advisor1", Role.COMMITTEE_REVIEWER), FINAL, 403);
        write(review + "/final", "committee1", Map.of("decision", "APPROVE", "version", 3), 400);
        write(review + "/final", "committee1", Map.of("decision", "REJECT", "version", 3), 400);
        var pending = read(path, "advisor1", 200);
        assertEquals("PENDING_FINAL", pending.path("status").asText());
        assertTrue(pending.at("/rounds/0/finalReview").isNull());
    }

    @Test
    void malformedDecisionsAndVersionsCannotAdvanceAnApplication() throws Exception {
        var id = draft();
        submit(id, 1);
        var path = "/api/reviews/" + id + "/initial";
        write(path, "ops1", Map.of("version", 2, "decision", 0), 400);
        write(path, "ops1", Map.of("version", 2.1, "decision", "APPROVE"), 400);
        write(path, "ops1", Map.of("version", 2, "decision", "ACCEPT"), 400);
        write(path, "ops1", Map.of("version", 2, "decision", "REJECT", "reason", "\u00a0"), 400);
        write(path, "ops1", Map.of("version", 2, "decision", "REJECT", "reason", "\ufeff \t"), 400);
        write(path, "ops1", Map.of("version", 2, "decision", "REJECT", "reason", "长".repeat(501)), 400);
        read("/api/market/listings/" + id + "?version=invalid", "customer1", 400);
        assertEquals("PENDING_INITIAL", read("/api/reviews/" + id, "ops1", 200).path("status").asText());
    }

    @Test
    void newOpeningTermsRequireARevisedSnapshotEvenWhenTheFundIsStillEligible() throws Exception {
        var id = pendingFinal();
        jdbc.update("UPDATE fund_pool SET opening_arrangement='每季开放', risk_notice='非开放期无法赎回' WHERE code='010201'");
        var state = write("/api/reviews/" + id + "/final", "committee1", FINAL, 200);
        assertEquals("REJECTED", state.path("status").asText());
        assertTrue(state.at("/rounds/0/finalReview/reason").asText().contains("开放安排"));
        assertEquals("", state.at("/rounds/0/snapshot/funds/0/openingArrangement").asText());
        var revised = submit(id, 4);
        assertEquals("每季开放", revised.at("/rounds/1/snapshot/funds/0/openingArrangement").asText());
        assertEquals("非开放期无法赎回", revised.at("/rounds/1/snapshot/funds/0/riskNotice").asText());
        assertEquals("", revised.at("/rounds/0/snapshot/funds/0/riskNotice").asText());
        write("/api/reviews/" + id + "/initial", "ops1", Map.of("version", 5, "decision", "APPROVE"), 200);
        write("/api/reviews/" + id + "/final", "committee1",
                Map.of("version", 6, "decision", "APPROVE", "riskLevel", "R3"), 200);
        var published = read("/api/market/listings/" + id + "?version=7", "customer1", 200);
        assertEquals("每季开放", published.at("/funds/0/openingArrangement").asText());
        assertEquals("非开放期无法赎回", published.at("/funds/0/riskNotice").asText());
        if (market != null) {
            var warning = read("/api/market/" + id, "customer1", 200).at("/terms/warning").asText();
            assertTrue(warning.contains("每季开放"));
            assertTrue(warning.contains("非开放期无法赎回"));
        }
    }

    @Test
    void differingCommitteeRatingAndNewlyIneligibleHoldingsReturnTheLockedApplication() throws Exception {
        var id = pendingFinal();
        var url = "/api/reviews/" + id + "/final";
        var rejected = write(url, "committee1", Map.of("version", 3, "decision", "APPROVE", "riskLevel", "R4"), 200);
        assertEquals("REJECTED", rejected.path("status").asText());
        assertEquals("R3", rejected.at("/rounds/0/snapshot/riskLevel").asText());
        assertEquals("R4", rejected.at("/rounds/0/finalReview/riskLevel").asText());
        assertTrue(rejected.at("/rounds/0/finalReview/reason").asText().contains("R4"));
        edit(id, 4, 200);
        submit(id, 5);
        write("/api/reviews/" + id + "/initial", "ops1", Map.of("version", 6, "decision", "APPROVE"), 200);
        jdbc.update("UPDATE fund_pool SET enabled = FALSE WHERE code = '010201'");
        var failed = write(url, "committee1", Map.of("version", 7, "decision", "APPROVE", "riskLevel", "R3"), 200);
        assertEquals("REJECTED", failed.path("status").asText());
        assertTrue(failed.at("/rounds/1/finalReview/reason").asText().contains("010201"));
        read("/api/market/listings/" + id, "customer1", 404);
    }

    @Test
    void listingRetryStopAndDelistNeverExposeAnUnconfirmedOrStaleVersion() throws Exception {
        var id = pendingFinal();
        var path = "/api/reviews/" + id;
        var listings = "/api/market/listings";
        try {
            syncAvailable = false;
            var state = write(path + "/final", "committee1", FINAL, 200);
            assertEquals("LISTED", state.path("status").asText());
            assertTrue(state.at("/listing/publishedAt").isNull());
            assertEquals("SYNC_FAILED", state.at("/events/0/result").asText());
            assertFalse(contains(read(listings, "customer1", 200), id));
            read(listings + "/" + id, "customer1", 404);
        } finally {
            syncAvailable = true;
        }
        var retry = Map.of("version", 4);
        write(path + "/retry", "committee1", retry, 403);
        write(path + "/retry", "ops1", Map.of("version", 3), 409);
        var visible = write(path + "/retry", "ops1", retry, 200);
        assertEquals("PUBLISHED", visible.at("/events/1/result").asText());
        assertEquals(4, visible.at("/listing/syncedVersion").asInt());
        write(path + "/retry", "ops1", retry, 409);
        assertTrue(contains(read(listings, "customer1", 200), id));
        assertEquals(id, published.requireCurrent(id, 4).productId());
        if (market != null) read("/api/market/" + id, "customer1", 200);
        assertThrows(ResponseStatusException.class, () -> published.requireCurrent(id, 3));
        read(listings, "ops1", 403);
        read(listings + "/" + id, "advisor1", 403);
        jdbc.update("UPDATE fund_pool SET risk_level = 0 WHERE code = '010201'");
        read(listings + "/" + id, "customer1", 404);
        jdbc.update("UPDATE fund_pool SET risk_level = 3, enabled = FALSE WHERE code = '010201'");
        read(listings + "/" + id, "customer1", 404);
        write(path + "/stop", "ops1", retry, 400);
        var stopped = write(path + "/stop", "ops1", Map.of("version", 4, "reason", "成份出库"), 200);
        assertEquals("LISTED", stopped.path("status").asText());
        assertTrue(stopped.at("/listing/stoppedAt").isTextual());
        if (market != null) read("/api/market/" + id, "customer1", 404);
        jdbc.update("UPDATE fund_pool SET enabled = TRUE WHERE code = '010201'");
        read(listings + "/" + id, "customer1", 404);
        write(path + "/retry", "ops1", Map.of("version", 5), 409);
        var delist = Map.of("version", 5, "reason", "投委会决定终止发行");
        write(path + "/delist", "ops1", delist, 403);
        var closed = write(path + "/delist", "committee1", delist, 200);
        assertEquals("DELISTED", closed.path("status").asText());
        assertEquals("DELISTED", closed.at("/events/3/result").asText());
        assertFalse(contains(read(listings, "customer2", 200), id));
        write("/api/products/" + id + "/reviews", "advisor1", submission(6), 409);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void auditWriteFailureRollsBackTheStateTransition() throws Exception {
        var id = draft();
        try {
            submit(id, 1);
            // A stale identity cannot satisfy the audit row's app_user foreign key.
            var missing = principal(UUID.randomUUID().toString(), "removed", Role.OPS_REVIEWER);
            write("/api/reviews/" + id + "/initial", missing, APPROVE, 409);
            var unchanged = read("/api/products/" + id + "/reviews", "advisor1", 200);
            assertEquals("PENDING_INITIAL", unchanged.path("status").asText());
            assertEquals(2, unchanged.path("version").asInt());
            assertTrue(unchanged.at("/rounds/0/initial").isNull());
        } finally {
            jdbc.update("DELETE FROM review_round WHERE product_id = ?", id);
            jdbc.update("DELETE FROM portfolio_product WHERE id = ?", id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void allocationSaveAndSubmissionCannotBothClaimOneDraftVersion() throws Exception {
        var id = draft();
        try {
            var send = post("/api/products/{id}/reviews", id).with(as("advisor1")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(submission(1)));
            var save = put("/api/portfolio/products/{id}", id).with(as("advisor1")).with(csrf())
                    .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of(
                            "version", 1, "funds", List.of(Map.of("code", "010201", "weight", "15")))));
            race(send, save);
            var state = read("/api/products/" + id + "/reviews", "advisor1", 200);
            var product = read("/api/products/" + id, "advisor1", 200);
            assertEquals(2, state.path("version").asInt());
            if (state.path("status").asText().equals("DRAFT")) {
                assertEquals(0, state.path("rounds").size());
                assertEquals("85.00", product.path("cashWeight").asText());
            } else {
                assertEquals("PENDING_INITIAL", state.path("status").asText());
                assertEquals("5.00", state.at("/rounds/0/snapshot/cashWeight").asText());
                var saved = product.path("funds");
                var snapshot = state.at("/rounds/0/snapshot/funds");
                assertEquals(saved.size(), snapshot.size());
                for (int index = 0; index < saved.size(); index++) {
                    for (String field : List.of("code", "name", "category", "weight")) {
                        assertEquals(saved.get(index).path(field), snapshot.get(index).path(field));
                    }
                }
            }
        } finally {
            jdbc.update("DELETE FROM review_round WHERE product_id = ?", id);
            jdbc.update("DELETE FROM portfolio_product WHERE id = ?", id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousFinalDecisionsCommitOnlyOnce() throws Exception {
        var id = pendingFinal();
        var url = "/api/reviews/" + id + "/final";
        try {
            var body = json.writeValueAsString(FINAL);
            race(post(url).with(as("committee1")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body),
                    post(url).with(as("committee1")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body));
            write(url, "committee1", FINAL, 409);
            var detail = read("/api/reviews/" + id, "committee1", 200);
            assertEquals(4, detail.path("version").asInt());
            assertEquals(1, detail.path("rounds").size());
            assertEquals("APPROVE", detail.at("/rounds/0/finalReview/decision").asText());
            assertEquals(1, detail.path("events").size());
            read("/api/market/listings/" + id + "?version=4", "customer2", 200);
        } finally {
            if (market != null) {
                jdbc.update("DELETE FROM market_target WHERE product_id = ?", id);
                jdbc.update("DELETE FROM market_product WHERE id = ?", id);
            }
            jdbc.update("DELETE FROM review_listing_event WHERE product_id = ?", id);
            jdbc.update("DELETE FROM review_listing WHERE product_id = ?", id);
            jdbc.update("DELETE FROM review_round WHERE product_id = ?", id);
            jdbc.update("DELETE FROM portfolio_product WHERE id = ?", id);
        }
    }

    private void race(MockHttpServletRequestBuilder first, MockHttpServletRequestBuilder second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var calls = List.of(first, second).stream().map(request -> pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return mvc.perform(request).andReturn().getResponse().getStatus();
            })).toList();
            var a = calls.getFirst().get(10, TimeUnit.SECONDS);
            var b = calls.getLast().get(10, TimeUnit.SECONDS);
            assertEquals(List.of(200, 409), List.of(a, b).stream().sorted().toList());
        }
    }

    private String draft() throws Exception {
        return write("/api/products/import", "advisor1",
                Map.of("sourceType", "STRATEGY", "sourceCode", "BALANCED"), 200).path("id").asText();
    }

    private String pendingFinal() throws Exception {
        var id = draft();
        submit(id, 1);
        write("/api/reviews/" + id + "/initial", "ops1", APPROVE, 200);
        return id;
    }

    private static boolean contains(JsonNode queue, String id) {
        return queue.findValuesAsText("productId").contains(id);
    }

    private Map<String, Object> submission(int version) {
        return Map.of("version", version, "materials", MATERIALS);
    }

    private JsonNode submit(String id, int version) throws Exception {
        return write("/api/products/" + id + "/reviews", "advisor1", submission(version), 200);
    }

    private void edit(String id, int version, int expected) throws Exception {
        update("/api/products/" + id, Map.of("name", "调整后的均衡组合", "strategyCode", "BALANCED",
                "featureCode", "BALANCED", "riskLevel", "R3", "version", version), expected);
    }

    private void allocate(String id, int version, int expected) throws Exception {
        update("/api/portfolio/products/" + id, Map.of("version", version, "concentrationNote", "内部说明",
                "funds", List.of(Map.of("code", "010201", "weight", "15"))), expected);
    }

    private void update(String url, Object body, int expected) throws Exception {
        mvc.perform(put(url).with(as("advisor1")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().is(expected));
    }

    private JsonNode read(String path, String username, int expected) throws Exception {
        var response = mvc.perform(get(path).with(as(username))).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private JsonNode write(String path, String username, Object body, int expected) throws Exception {
        return write(path, as(username), body, expected);
    }

    private JsonNode write(String path, RequestPostProcessor actor, Object body, int expected) throws Exception {
        var response = mvc.perform(post(path).with(actor).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body))).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray()).path("data");
    }

    private RequestPostProcessor as(String username) {
        return actor(username, switch (username) {
            case "ops1" -> Role.OPS_REVIEWER;
            case "committee1" -> Role.COMMITTEE_REVIEWER;
            case "advisor1", "advisor2" -> Role.ADVISOR;
            default -> Role.CUSTOMER;
        });
    }

    private RequestPostProcessor actor(String username, Role role) {
        var id = jdbc.queryForObject("SELECT id FROM app_user WHERE username = ?", String.class, username);
        return principal(id, username, role);
    }

    private RequestPostProcessor principal(String id, String username, Role role) {
        var user = new CurrentUser(id, username, username, List.of(role), role.permissions());
        return authentication(new UsernamePasswordAuthenticationToken(user, "",
                role.permissions().stream().map(SimpleGrantedAuthority::new).toList()));
    }
}
