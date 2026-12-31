package io.printfarm.controllers;

import io.printfarm.api.orders.OrdersApi;
import io.printfarm.api.orders.model.OrderRequest;
import io.printfarm.api.orders.model.OrderView;
import io.printfarm.mapper.ApiMapper;
import io.printfarm.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class OrderController implements OrdersApi {

    private final OrderService orders;
    private final ApiMapper mapper;

    @Override
    public ResponseEntity<OrderView> submitOrder(OrderRequest request) {
        return ResponseEntity.accepted().body(view(orders.submit(mapper.toCommand(request))));
    }

    @Override
    public ResponseEntity<OrderView> getOrder(UUID id) {
        return ResponseEntity.ok(view(id));
    }

    @Override
    public ResponseEntity<OrderView> cancelOrder(UUID id) {
        orders.cancel(id);
        return ResponseEntity.ok(view(id));
    }

    private OrderView view(UUID id) {
        var detail = orders.describe(id);
        var status = detail.status();
        return new OrderView().id(id).state(status.state()).accepted(status.accepted()).reason(detail.reason())
                .remaining(status.remaining()).forecast(mapper.asDate(status.forecast()))
                .attempts(detail.history().stream().map(mapper::toView).toList());
    }
}
