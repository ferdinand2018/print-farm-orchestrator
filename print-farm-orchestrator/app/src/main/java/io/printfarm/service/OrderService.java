package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.Attempt;
import io.printfarm.model.OrderCommand;
import io.printfarm.model.OrderDetail;
import io.printfarm.model.OrderStatus;
import io.printfarm.model.PrintOrder;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.Stage;
import io.printfarm.repository.AttemptRepository;
import io.printfarm.repository.PrintOrderRepository;
import io.printfarm.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static io.printfarm.constants.FarmConstants.ORDER_CANCELLED;
import static io.printfarm.constants.FarmConstants.ORDER_CREATED;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService implements OrderGatewayService {

    private final PrintOrderRepository orders;
    private final AttemptRepository attempts;
    private final ScheduleRepository schedules;
    private final OutboxService outbox;
    private final FarmMetrics metrics;

    @Override
    @Transactional
    public UUID submit(OrderCommand request) {
        validate(request);
        var schedule = schedules.acquire();
        var existing = orders.findBySourceAndExternalId(request.source(), request.externalId());
        if (existing.isPresent()) {
            return resolveDuplicate(existing.get(), request);
        }
        var order = orders.save(newOrder(request));
        schedule.changed();
        outbox.record(order.getId(), ORDER_CREATED, request.quantity());
        metrics.orderCreated();
        log.info("Order {} accepted for planning", order.getId());
        return order.getId();
    }

    private void validate(OrderCommand request) {
        boolean invalidField = Stream.of(request.source(), request.externalId(), request.model(),
                        request.material(), request.color())
                .anyMatch(value -> value == null || value.isBlank() || value.length() > 80);
        if (invalidField || request.quantity() < 1 || request.quantity() > 1000 || request.dueAt() == null) {
            throw new ValidationException("Invalid order");
        }
    }

    private UUID resolveDuplicate(PrintOrder order, OrderCommand request) {
        boolean sameOrder = order.getModel().equals(request.model())
                && order.getColor().equals(request.color())
                && order.getMaterial().equals(request.material())
                && order.getQuantity() == request.quantity()
                && order.isUrgent() == request.urgent()
                && order.getDueAt().equals(request.dueAt().truncatedTo(ChronoUnit.MICROS));
        if (!sameOrder) {
            throw new ApplicationException(ErrorCode.ORDER_CONFLICT);
        }
        return order.getId();
    }

    private PrintOrder newOrder(OrderCommand request) {
        return PrintOrder.builder()
                .id(UUID.randomUUID())
                .source(request.source())
                .externalId(request.externalId())
                .model(request.model())
                .material(request.material())
                .color(request.color())
                .quantity(request.quantity())
                .dueAt(request.dueAt().truncatedTo(ChronoUnit.MICROS))
                .urgent(request.urgent())
                .createdAt(Instant.now())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public OrderStatus get(UUID id) {
        return describe(id).status();
    }

    @Transactional(readOnly = true)
    public OrderDetail describe(UUID id) {
        var order = findOrder(id);
        var history = attempts.findAllByOrderIdOrderByStartAt(id);
        var open = openAttempts(history);
        int remaining = order.getQuantity() - order.getAccepted();
        String state = orderState(order, open);
        var status = new OrderStatus(id, state, order.getAccepted(), remaining, forecast(open, remaining));
        return new OrderDetail(status, history, order.getReason());
    }

    private String orderState(PrintOrder order, List<Attempt> open) {
        if (order.isCancelled()) {
            return "CANCELLED";
        }
        if (order.getAccepted() == order.getQuantity()) {
            return "DONE";
        }
        return open.isEmpty() ? "QUEUED" : "IN_PROGRESS";
    }

    private Instant forecast(List<Attempt> open, int remaining) {
        int assigned = open.stream().mapToInt(Attempt::getPieces).sum();
        if (assigned != remaining) {
            return null;
        }
        return open.stream().map(Attempt::getEndAt).max(Instant::compareTo).orElse(null);
    }

    @Transactional
    public void cancel(UUID id) {
        var schedule = schedules.acquire();
        var order = findOrder(id);
        if (order.isCancelled()) {
            return;
        }
        cancelUnstartedAttempts(order);
        order.setCancelled(true);
        schedule.changed();
        outbox.record(id, ORDER_CANCELLED, order.getAccepted());
    }

    private void cancelUnstartedAttempts(PrintOrder order) {
        var open = openAttempts(attempts.findAllByOrderIdOrderByStartAt(order.getId()));
        if (order.getAccepted() == order.getQuantity() || open.stream().anyMatch(a -> a.getState() != Stage.PLANNED)) {
            throw new ApplicationException(ErrorCode.INVALID_ORDER_STATE);
        }
        open.forEach(attempt -> attempt.setState(Stage.CANCELLED));
    }

    private PrintOrder findOrder(UUID id) {
        return orders.findById(id).orElseThrow(() -> new ApplicationException(ErrorCode.ORDER_NOT_FOUND));
    }

    private List<Attempt> openAttempts(List<Attempt> history) {
        return history.stream().filter(attempt -> Stage.OPEN.contains(attempt.getState())).toList();
    }
}
