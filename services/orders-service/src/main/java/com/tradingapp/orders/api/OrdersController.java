package com.tradingapp.orders.api;

import com.tradingapp.orders.api.Dtos.InstrumentsView;
import com.tradingapp.orders.api.Dtos.OrderView;
import com.tradingapp.orders.api.Dtos.OrdersView;
import com.tradingapp.orders.api.Dtos.PlaceRequest;
import com.tradingapp.orders.api.Dtos.PortfolioView;
import com.tradingapp.orders.api.Dtos.PreviewRequest;
import com.tradingapp.orders.api.Dtos.PreviewView;
import com.tradingapp.orders.context.RequestContext;
import com.tradingapp.orders.domain.OrderRequest;
import com.tradingapp.orders.domain.OrderStatus;
import com.tradingapp.orders.service.OrderService;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Orders API (E2-S2), paper trading only. The contract is {@code /openapi.yaml}. */
@RestController
public class OrdersController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    public static final String REPLAYED = "Idempotent-Replayed";

    private final OrderService service;

    public OrdersController(OrderService service) {
        this.service = service;
    }

    @PostMapping("/orders/preview")
    public PreviewView preview(RequestContext ctx, @RequestBody PreviewRequest body) {
        OrderRequest request =
                new OrderRequest(body.symbol(), body.side(), body.type(), body.quantity(), body.limitPrice());
        return PreviewView.of(service.preview(ctx, request));
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderView> place(
            RequestContext ctx,
            @RequestHeader(name = IDEMPOTENCY_KEY, required = false) String idempotencyKey,
            @RequestBody PlaceRequest body) {
        OrderService.Placement placed = service.place(ctx, body.previewId(), idempotencyKey);
        OrderView view = OrderView.of(placed.order());
        if (placed.replayed())
            return ResponseEntity.ok().header(REPLAYED, "true").body(view);
        return ResponseEntity.status(HttpStatus.CREATED)
                .location(URI.create("/orders/" + view.id()))
                .body(view);
    }

    @GetMapping("/orders")
    public OrdersView orders(RequestContext ctx, @RequestParam(required = false) OrderStatus status) {
        return new OrdersView(
                service.orders(ctx, status).stream().map(OrderView::of).toList());
    }

    @GetMapping("/orders/{orderId}")
    public OrderView order(RequestContext ctx, @PathVariable String orderId) {
        return OrderView.of(service.order(ctx, orderId));
    }

    @DeleteMapping("/orders/{orderId}")
    public OrderView cancel(RequestContext ctx, @PathVariable String orderId) {
        return OrderView.of(service.cancel(ctx, orderId));
    }

    @GetMapping("/portfolio")
    public PortfolioView portfolio(RequestContext ctx) {
        return PortfolioView.of(service.portfolio(ctx), service.instruments());
    }

    @GetMapping("/instruments")
    public InstrumentsView instruments() {
        return new InstrumentsView(service.instruments());
    }
}
