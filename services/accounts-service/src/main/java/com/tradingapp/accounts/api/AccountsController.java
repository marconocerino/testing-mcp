package com.tradingapp.accounts.api;

import com.tradingapp.accounts.context.RequestContext;
import com.tradingapp.accounts.service.AccountsService;
import com.tradingapp.accounts.service.Views.AccountView;
import com.tradingapp.accounts.service.Views.AccountsView;
import com.tradingapp.accounts.service.Views.BalanceView;
import com.tradingapp.accounts.service.Views.BalancesView;
import com.tradingapp.accounts.service.Views.ConnectionsView;
import com.tradingapp.accounts.service.Views.CustomerView;
import com.tradingapp.accounts.service.Views.SpendingView;
import com.tradingapp.accounts.service.Views.SummaryView;
import com.tradingapp.accounts.service.Views.TransactionsView;
import java.time.LocalDate;
import java.time.YearMonth;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only accounts API (E2-S1). The contract is {@code /openapi.yaml}. */
@RestController
public class AccountsController {

    private final AccountsService service;

    public AccountsController(AccountsService service) {
        this.service = service;
    }

    @GetMapping("/customers/current")
    public CustomerView customer(RequestContext ctx) {
        return service.customer(ctx);
    }

    @GetMapping("/connections")
    public ConnectionsView connections(RequestContext ctx) {
        return service.connections(ctx);
    }

    @GetMapping("/accounts")
    public AccountsView accounts(RequestContext ctx) {
        return service.accounts(ctx);
    }

    @GetMapping("/accounts/{accountId}")
    public AccountView account(RequestContext ctx, @PathVariable String accountId) {
        return service.account(ctx, accountId);
    }

    @GetMapping("/balances")
    public BalancesView balances(RequestContext ctx) {
        return service.balances(ctx);
    }

    @GetMapping("/accounts/{accountId}/balance")
    public BalanceView balance(RequestContext ctx, @PathVariable String accountId) {
        return service.balance(ctx, accountId);
    }

    @GetMapping("/accounts/{accountId}/transactions")
    public TransactionsView transactions(
            RequestContext ctx,
            @PathVariable String accountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) Integer limit) {
        return service.transactions(ctx, accountId, from, to, cursor, limit);
    }

    @GetMapping("/summary")
    public SummaryView summary(RequestContext ctx) {
        return service.summary(ctx);
    }

    @GetMapping("/spending")
    public SpendingView spending(
            RequestContext ctx, @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month) {
        return service.spending(ctx, month);
    }
}
