package com.tradingapp.accounts.api;

import static com.atlassian.oai.validator.mockmvc.OpenApiValidationMatchers.openApi;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.atlassian.oai.validator.OpenApiInteractionValidator;
import com.atlassian.oai.validator.report.LevelResolver;
import com.atlassian.oai.validator.report.ValidationReport;
import com.jayway.jsonpath.JsonPath;
import com.tradingapp.accounts.config.FixedClockConfig;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * E2-S1 API behaviour. Every response, errors included, is checked against the published OpenAPI
 * spec ({@code static/openapi.yaml}): the contract tests.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(FixedClockConfig.class)
class AccountsApiTest {

    private static final String SPEC = "static/openapi.yaml";

    @Autowired
    MockMvc mvc;

    /** Checks requests and responses against the spec. */
    private static final OpenApiInteractionValidator VALIDATOR =
            OpenApiInteractionValidator.createFor(SPEC).build();

    /** For deliberately invalid requests: only the (error) response is checked against the spec. */
    private static final OpenApiInteractionValidator RESPONSE_VALIDATOR = OpenApiInteractionValidator.createFor(SPEC)
            .withLevelResolver(LevelResolver.create()
                    .withLevel("validation.request", ValidationReport.Level.IGNORE)
                    .build())
            .build();

    private ResultActions call(String user, MockHttpServletRequestBuilder request) throws Exception {
        if (user != null) request.header("X-User-Id", user);
        return mvc.perform(request).andExpect(openApi().isValid(VALIDATOR));
    }

    private ResultActions callInvalid(String user, MockHttpServletRequestBuilder request) throws Exception {
        if (user != null) request.header("X-User-Id", user);
        return mvc.perform(request).andExpect(openApi().isValid(RESPONSE_VALIDATOR));
    }

    private String body(String user, String url) throws Exception {
        return call(user, get(url))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
    }

    private String accountId(String user, String name) throws Exception {
        List<String> ids = JsonPath.read(body(user, "/accounts"), "$.accounts[?(@.displayName == '" + name + "')].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    @Test
    void listsTheUsersAccountsAcrossBanks() throws Exception {
        call("user-1", get("/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts.length()").value(4))
                .andExpect(jsonPath("$.accounts[*].displayName")
                        .value(org.hamcrest.Matchers.containsInAnyOrder(
                                "Everyday", "Savings", "Trading cash", "Portfolio")))
                .andExpect(jsonPath("$.accounts[*].providerName").value(hasItem("Mock Brokerage")))
                .andExpect(jsonPath("$.unavailableConnections.length()").value(0));
    }

    @Test
    void balancesHaveCurrencyAndAsOf() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        call("user-1", get("/accounts/" + everyday + "/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(everyday))
                .andExpect(jsonPath("$.current").value(4812.10))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.asOf").value("2026-11-27T15:00:00Z"));

        call("user-1", get("/balances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balances.length()").value(4))
                .andExpect(jsonPath("$.balances[*].currency").value(everyItem(org.hamcrest.Matchers.is("USD"))));
    }

    @Test
    void investmentAccountsHaveNoAvailableBalance() throws Exception {
        String portfolio = accountId("user-1", "Portfolio");
        call("user-1", get("/accounts/" + portfolio + "/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").doesNotExist());
    }

    @Test
    void transactionsArePaginatedByCursorWithoutGapsOrRepeats() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        String window = "from=2026-09-01&to=2026-11-27";
        String whole = body("user-1", "/accounts/" + everyday + "/transactions?" + window + "&limit=500");
        List<String> all = JsonPath.read(whole, "$.transactions[*].id");
        assertThat(all).hasSizeGreaterThan(25);
        assertThat((Map<String, Object>) JsonPath.read(whole, "$")).doesNotContainKey("nextCursor");

        List<String> paged = new ArrayList<>();
        String cursor = null;
        do {
            String url = "/accounts/" + everyday + "/transactions?" + window + "&limit=10"
                    + (cursor != null ? "&cursor=" + cursor : "");
            String page = body("user-1", url);
            List<String> ids = JsonPath.read(page, "$.transactions[*].id");
            assertThat(ids.size()).isLessThanOrEqualTo(10);
            paged.addAll(ids);
            Map<String, Object> doc = JsonPath.read(page, "$");
            cursor = (String) doc.get("nextCursor");
        } while (cursor != null);

        assertThat(paged).containsExactlyElementsOf(all);
        assertThat(new HashSet<>(paged)).hasSize(paged.size());
    }

    @Test
    void transactionsStayInsideTheDateWindowAndShowPendingOnes() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        String page = body("user-1", "/accounts/" + everyday + "/transactions?from=2026-11-20&to=2026-11-27&limit=500");
        List<String> dates = JsonPath.read(page, "$.transactions[*].transactionDate");
        assertThat(dates).isNotEmpty().allSatisfy(d -> assertThat(d).isBetween("2026-11-20", "2026-11-27"));
        List<String> pending = JsonPath.read(page, "$.transactions[?(@.status == 'PENDING')].transactionDate");
        assertThat(pending).allSatisfy(d -> assertThat(d).isIn("2026-11-26", "2026-11-27"));
    }

    @Test
    void ninetyDaysOfHistoryAreAvailable() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        String page = body("user-1", "/accounts/" + everyday + "/transactions?from=2026-08-30&to=2026-09-05&limit=500");
        List<String> dates = JsonPath.read(page, "$.transactions[*].transactionDate");
        assertThat(dates).isNotEmpty();
    }

    @Test
    void anotherUsersAccountIsForbidden() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        for (String path : List.of("", "/balance", "/transactions")) {
            call("user-2", get("/accounts/" + everyday + path))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        call("user-2", get("/accounts")).andExpect(jsonPath("$.accounts[*].id").value(not(hasItem(everyday))));
    }

    @Test
    void requestsWithoutAUserAreRejected() throws Exception {
        callInvalid(null, get("/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void unknownAccountsAreNotFound() throws Exception {
        call("user-1", get("/accounts/nope/balance"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void badQueriesAreExplained() throws Exception {
        String everyday = accountId("user-1", "Everyday");
        call("user-1", get("/accounts/" + everyday + "/transactions?from=2026-11-20&to=2026-11-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        callInvalid("user-1", get("/accounts/" + everyday + "/transactions?from=yesterday"))
                .andExpect(status().isBadRequest());

        String first = body("user-1", "/accounts/" + everyday + "/transactions?from=2026-09-01&to=2026-11-27&limit=5");
        String cursor = JsonPath.read(first, "$.nextCursor");
        // A cursor only works with the query it came from.
        call("user-1", get("/accounts/" + everyday + "/transactions?from=2026-10-01&to=2026-11-27&cursor=" + cursor))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    }

    @Test
    void anExpiredConsentIsReportedAndTheOtherBanksStillAnswer() throws Exception {
        call("user-3", get("/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accounts.length()").value(3))
                .andExpect(jsonPath("$.unavailableConnections[0].connectionId").value("conn-5"))
                .andExpect(jsonPath("$.unavailableConnections[0].code").value("CONSENT_EXPIRED"));

        call("user-3", get("/connections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connections[?(@.id == 'conn-5')].status").value(hasItem("CONSENT_EXPIRED")));

        String expiredAccount = new com.tradingapp.accounts.domain.AccountId("conn-5", "brk-5001").encode();
        call("user-3", get("/accounts/" + expiredAccount + "/balance"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONSENT_EXPIRED"));
    }

    @Test
    void summaryAddsUpTheBalances() throws Exception {
        String summary = body("user-1", "/summary");
        assertThat(new BigDecimal(JsonPath.read(summary, "$.cash").toString()))
                .isEqualByComparingTo("16306.35"); // 4812.10 + 9650.00 + 1844.25
        assertThat(new BigDecimal(JsonPath.read(summary, "$.invested").toString()))
                .isEqualByComparingTo("31904.20");
        assertThat(new BigDecimal(JsonPath.read(summary, "$.totalBalance").toString()))
                .isEqualByComparingTo("48210.55");

        String withCard = body("user-3", "/summary");
        assertThat(new BigDecimal(JsonPath.read(withCard, "$.owed").toString())).isEqualByComparingTo("845.30");
        assertThat(new BigDecimal(JsonPath.read(withCard, "$.totalBalance").toString()))
                .isEqualByComparingTo("5674.70"); // 1520 + 5000 - 845.30; the expired brokerage is missing
        assertThat((List<?>) JsonPath.read(withCard, "$.unavailableConnections"))
                .hasSize(1);
    }

    @Test
    void spendingGroupsMoneyOutByCategory() throws Exception {
        String spending = body("user-1", "/spending?month=2026-11");
        assertThat((String) JsonPath.read(spending, "$.month")).isEqualTo("2026-11");
        List<String> categories = JsonPath.read(spending, "$.categories[*].category");
        assertThat(categories).contains("HOUSING").doesNotContain("TRANSFER", "INCOME", "INVESTMENT");
        List<Number> amounts = JsonPath.read(spending, "$.categories[*].amount");
        BigDecimal sum =
                amounts.stream().map(n -> new BigDecimal(n.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(new BigDecimal(JsonPath.read(spending, "$.total").toString()))
                .isEqualByComparingTo(sum);
    }

    @Test
    void theCustomerIsTheCallingUser() throws Exception {
        call("user-1", get("/customers/current"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Jordan Doe"));
    }

    @Test
    void theOpenApiSpecIsPublished() throws Exception {
        mvc.perform(get("/openapi.yaml"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("operationId: getAccountTransactions")));
    }
}
