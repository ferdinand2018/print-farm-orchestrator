package io.printfarm.service;

import io.printfarm.model.OrderCommand;
import io.printfarm.model.OrderStatus;

import java.util.UUID;

public interface OrderGatewayService {

    UUID submit(OrderCommand command);

    OrderStatus get(UUID id);
}
