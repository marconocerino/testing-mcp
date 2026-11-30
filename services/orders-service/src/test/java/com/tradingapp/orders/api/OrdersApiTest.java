package com.tradingapp.orders.api;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.jayway.jsonpath.JsonPath;
import com.tradingapp.orders.support.TestSupport;
import com.tradingapp.orders.support.TestSupport.MutableClock;
import com.tradingapp.orders.support.TestSupport.ScriptedVerifier;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * E2-S2 acceptance criteria. Every response is checked against the published OpenAPI spec. Tests
 * that change state use a fresh user (each gets a new paper account), so they don't interfere.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestSupport.class)
class OrdersApiTest {

    private static final String SPEC = "static/openapi.yaml";
    private static final OpenApiInteractionValidator VALIDATOR =
            OpenApiInteractionValidator.createFor(SPEC).build();
    private static final OpenApiInteractionValidator RESPONSE_VALIDATOR = OpenApiInteractionValidator.createFor(SPEC)
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request", ValidationReport.Level.IGNORE)
                    .build())
            .build();

    @Autowired
    MockMvc mvc;

    @Autowired
    MutableClock clock;

    @Autowired
    ScriptedVerifier verifier;

    @BeforeEach
    void reset() {
        clock.set(TestSupport.MARKET_OPEN);
        verifier.reset();
    }

    private static String newUser() {
        return "t-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions call(String user, MockHttpServletRequestBuilder request) throws Exception {
        if (user != null) request.header("X-User-Id", user);
        return mvc.perform(request).andExpect(openApi().isValid(VALIDATOR));
    }

    /** For requests that break the contract on purpose: only the response is checked. */
    private ResultActions callInvalid(String user, MockHttpServletRequestBuilder request) throws Exception {
        if (user != null) request.header("X-User-Id", user);
        return mvc.perform(request).andExpect(openApi().isValid(RESPONSE_VALIDATOR));
    }

    private ResultActions preview(String user, String json) throws Exception {
        return call(
                user,
                post("/orders/preview").contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private String previewId(String user, String json) throws Exception {
        String body = preview(user, json)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.previewId");
    }

    private ResultActions place(String user, String previewId, String key) throws Exception {
        MockHttpServletRequestBuilder req = post("/orders")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"previewId\":\"" + previewId + "\"}");
        if (key != null) req.header("Idempotency-Key", key);
        return key == null ? callInvalid(user, req) : call(user, req);
    }

    private int orderCount(String user) throws Exception {
        String body = call(user, get("/orders")).andReturn().getResponse().getContentAsString();
        return ((List<?>) JsonPath.read(body, "$.orders")).size();
    }

    private static final String BUY_10_ALPN = """
            {"symbol":"ALPN","side":"BUY","type":"MARKET","quantity":10}""";

    // --- preview ---------------------------------------------------------------------------------

    @Test
    void previewEstimatesCostFeesAndResultingPositionAndPlacesNothing() throws Exception {
        String user = newUser();
        preview(user, BUY_10_ALPN)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("ALPN"))
                .andExpect(jsonPath("$.estimatedPrice").value(128.55))
                .andExpect(jsonPath("$.estimatedAmount").value(1285.50))
                .andExpect(jsonPath("$.estimatedFees").value(1.29))
                .andExpect(jsonPath("$.estimatedTotal").value(1286.79))
                .andExpect(jsonPath("$.resultingPosition").value(10))
                .andExpect(jsonPath("$.resultingBuyingPower").value(8713.21))
                .andExpect(jsonPath("$.expiresAt").value("2026-11-27T15:02:00Z"))
                .andExpect(jsonPath("$.warnings").isArray());

        assertThat(orderCount(user)).isZero();
        call(user, get("/portfolio")).andExpect(jsonPath("$.cash").value(10000.00));
    }

    @Test
    void previewWarnsWithoutBlocking() throws Exception {
        preview(newUser(), """
                        {"symbol":"VELO","side":"BUY","type":"LIMIT","quantity":100,"limitPrice":45.00}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings[*].code").value(hasItem("LIMIT_FAR_FROM_PRICE")))
                .andExpect(jsonPath("$.warnings[*].code").value(hasItem("WILL_NOT_FILL_NOW")));
    }

    @Test
    void unknownInstrumentsAreRejectedNextToTheField() throws Exception {
        preview(newUser(), """
                        {"symbol":"ZZZZ","side":"BUY","type":"MARKET","quantity":1}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].code").value("UNKNOWN_INSTRUMENT"))
                .andExpect(jsonPath("$.errors[0].field").value("symbol"));
    }

    @Test
    void quantitiesAtOrBelowZeroAreRejected() throws Exception {
        for (String qty : List.of("0", "-5", "1.5")) {
            preview(newUser(), "{\"symbol\":\"ALPN\",\"side\":\"BUY\",\"type\":\"MARKET\",\"quantity\":" + qty + "}")
                    .andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.errors[0].code").value("INVALID_QUANTITY"))
                    .andExpect(jsonPath("$.errors[0].field").value("quantity"));
        }
    }

    @Test
    void insufficientFundsAreRejected() throws Exception {
        preview(newUser(), """
                        {"symbol":"ALPN","side":"BUY","type":"MARKET","quantity":100}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].code").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.errors[0].field").value("quantity"));
    }

    @Test
    void sellingMoreThanHeldIsRejected() throws Exception {
        preview(newUser(), """
                        {"symbol":"ALPN","side":"SELL","type":"MARKET","quantity":1}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].code").value("INSUFFICIENT_POSITION"));
    }

    @Test
    void outOfHoursMarketOrdersAreRejectedButLimitOrdersQueue() throws Exception {
        clock.set(TestSupport.WEEKEND);
        String user = newUser();
        preview(user, BUY_10_ALPN)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].code").value("MARKET_CLOSED"))
                .andExpect(jsonPath("$.errors[0].field").value("type"));

        String id = previewId(user, """
                {"symbol":"ALPN","side":"BUY","type":"LIMIT","quantity":2,"limitPrice":130.00}""");
        place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void severalProblemsAreReportedTogether() throws Exception {
        preview(newUser(), """
                        {"side":"BUY","type":"LIMIT","quantity":0}""")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[*].field")
                        .value(org.hamcrest.Matchers.containsInAnyOrder("symbol", "quantity", "limitPrice")));
    }

    @Test
    void malformedBodiesAreBadRequests() throws Exception {
        callInvalid(
                        newUser(),
                        post("/orders/preview")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                        {"symbol":"ALPN","side":"HOLD","type":"MARKET","quantity":1}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    // --- place -----------------------------------------------------------------------------------

    @Test
    void placingAFreshPreviewFillsTheOrderAndShowsItInTheList() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        String body = place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("FILLED"))
                .andExpect(jsonPath("$.filledQuantity").value(10))
                .andExpect(jsonPath("$.total").value(1286.79))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String orderId = JsonPath.read(body, "$.id");

        call(user, get("/orders")).andExpect(jsonPath("$.orders[0].id").value(orderId));
        call(user, get("/orders/" + orderId)).andExpect(jsonPath("$.status").value("FILLED"));
        call(user, get("/portfolio"))
                .andExpect(jsonPath("$.cash").value(8713.21))
                .andExpect(jsonPath("$.positions[0].symbol").value("ALPN"))
                .andExpect(jsonPath("$.positions[0].quantity").value(10));
    }

    @Test
    void placeRequiresAPreviewLessThanTwoMinutesOld() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        clock.advance(Duration.ofMinutes(2));
        place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PREVIEW_EXPIRED"));
        assertThat(orderCount(user)).isZero();

        String fresh = previewId(user, BUY_10_ALPN);
        clock.advance(Duration.ofSeconds(119));
        place(user, fresh, UUID.randomUUID().toString()).andExpect(status().isCreated());
    }

    @Test
    void placeRejectsUnknownAndOtherUsersPreviews() throws Exception {
        String user = newUser();
        place(user, "prv_nope", UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PREVIEW_NOT_FOUND"));

        String someoneElses = previewId(newUser(), BUY_10_ALPN);
        place(user, someoneElses, UUID.randomUUID().toString())
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PREVIEW_NOT_FOUND"));
    }

    @Test
    void aRepeatedIdempotencyKeyNeverCreatesASecondOrder() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        String key = UUID.randomUUID().toString();
        String first = place(user, id, key)
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        place(user, id, key)
                .andExpect(status().isOk())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.id").value((String) JsonPath.read(first, "$.id")));

        assertThat(orderCount(user)).isEqualTo(1);
        call(user, get("/portfolio"))
                .andExpect(jsonPath("$.positions[0].quantity").value(10));
    }

    @Test
    void anIdempotencyKeyCannotBeReusedForAnotherOrder() throws Exception {
        String user = newUser();
        String key = UUID.randomUUID().toString();
        place(user, previewId(user, BUY_10_ALPN), key).andExpect(status().isCreated());
        place(user, previewId(user, BUY_10_ALPN), key)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        assertThat(orderCount(user)).isEqualTo(1);
    }

    @Test
    void aPreviewPlacesAtMostOnce() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        place(user, id, UUID.randomUUID().toString()).andExpect(status().isCreated());
        place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PREVIEW_ALREADY_USED"));
        assertThat(orderCount(user)).isEqualTo(1);
    }

    @Test
    void placeNeedsAnIdempotencyKey() throws Exception {
        String user = newUser();
        place(user, previewId(user, BUY_10_ALPN), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        assertThat(orderCount(user)).isZero();
    }

    @Test
    void placeValidatesAgainOnTheServer() throws Exception {
        String user = newUser();
        // Two previews that each fit the buying power, but not both.
        String a = previewId(user, """
                {"symbol":"ALPN","side":"BUY","type":"MARKET","quantity":60}""");
        String b = previewId(user, """
                {"symbol":"ALPN","side":"BUY","type":"MARKET","quantity":60}""");
        place(user, a, UUID.randomUUID().toString()).andExpect(status().isCreated());
        place(user, b, UUID.randomUUID().toString())
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].code").value("INSUFFICIENT_FUNDS"));
        assertThat(orderCount(user)).isEqualTo(1);
    }

    // --- verifier --------------------------------------------------------------------------------

    @Test
    void placeIsCheckedByTheVerifierFirstAndRecordedWithDigestsOnly() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        place(user, id, UUID.randomUUID().toString()).andExpect(status().isCreated());

        assertThat(verifier.checks).extracting(c -> c.action()).containsExactly("orders.place");
        assertThat(verifier.blocks).extracting(b -> b.action()).containsExactly("orders.preview", "orders.place");
        // The place block references the preview block.
        assertThat(verifier.blocks.get(1).references()).containsExactly("block-1");
        for (var block : verifier.blocks) {
            String text = block.toString();
            assertThat(text).doesNotContain("ALPN", "128.55", "1286.79", user);
            assertThat(block.inputDigest()).startsWith("sha256:");
        }
    }

    @Test
    void aDeniedCheckStopsThePlacement() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        verifier.mode = ScriptedVerifier.Mode.DENY;
        place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VERIFIER_DENIED"));
        assertThat(orderCount(user)).isZero();
    }

    @Test
    void aCheckThatTimesOutStopsThePlacement() throws Exception {
        String user = newUser();
        String id = previewId(user, BUY_10_ALPN);
        verifier.mode = ScriptedVerifier.Mode.HANG;
        place(user, id, UUID.randomUUID().toString())
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("VERIFIER_UNAVAILABLE"));
        assertThat(orderCount(user)).isZero();
    }

    // --- states, ownership, cancel ---------------------------------------------------------------

    @Test
    void everyOrderStateIsQueryable() throws Exception {
        for (String s : List.of("PENDING", "PARTIALLY_FILLED", "FILLED", "CANCELLED", "REJECTED")) {
            call("user-1", get("/orders?status=" + s))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.orders[*].status").value(hasItem(s)))
                    .andExpect(jsonPath("$.orders[?(@.status != '" + s + "')]").value(hasSize(0)));
        }
    }

    @Test
    void anotherUsersOrderIsForbidden() throws Exception {
        call("user-2", get("/orders/ord_seed_u1_1"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        call("user-2", delete("/orders/ord_seed_u1_1")).andExpect(status().isForbidden());
        call("user-1", get("/orders/nope")).andExpect(status().isNotFound());
    }

    @Test
    void openOrdersCanBeCancelledAfterAVerifierCheck() throws Exception {
        String user = newUser();
        String id = previewId(user, """
                {"symbol":"VELO","side":"BUY","type":"LIMIT","quantity":5,"limitPrice":50.00}""");
        String body = place(user, id, UUID.randomUUID().toString())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        String orderId = JsonPath.read(body, "$.id");
        call(user, get("/portfolio")).andExpect(jsonPath("$.buyingPower").value(9749.00));

        verifier.mode = ScriptedVerifier.Mode.DENY;
        call(user, delete("/orders/" + orderId)).andExpect(status().isForbidden());
        call(user, get("/orders/" + orderId)).andExpect(jsonPath("$.status").value("PENDING"));

        verifier.mode = ScriptedVerifier.Mode.ALLOW;
        call(user, delete("/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        call(user, get("/portfolio")).andExpect(jsonPath("$.buyingPower").value(10000.00));
        assertThat(verifier.blocks).extracting(b -> b.action()).contains("orders.cancel");
    }

    @Test
    void filledOrdersCannotBeCancelled() throws Exception {
        String user = newUser();
        String body = place(
                        user, previewId(user, BUY_10_ALPN), UUID.randomUUID().toString())
                .andReturn()
                .getResponse()
                .getContentAsString();
        call(user, delete("/orders/" + JsonPath.read(body, "$.id")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_CANCELLABLE"));
    }

    @Test
    void requestsWithoutAUserAreRejected() throws Exception {
        callInvalid(null, get("/orders")).andExpect(status().isUnauthorized());
    }

    @Test
    void instrumentsAndTheSpecArePublished() throws Exception {
        call(null, get("/instruments")).andExpect(jsonPath("$.instruments", hasSize(5)));
        mvc.perform(get("/openapi.yaml")).andExpect(status().isOk());
    }
}
