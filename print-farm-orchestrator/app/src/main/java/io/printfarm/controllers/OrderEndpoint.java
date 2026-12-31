package io.printfarm.controllers;

import io.printfarm.model.OrderCommand;
import io.printfarm.model.soap.orders.OrderMessages.StatusRequest;
import io.printfarm.model.soap.orders.OrderMessages.StatusResponse;
import io.printfarm.model.soap.orders.OrderMessages.SubmitRequest;
import io.printfarm.model.soap.orders.OrderMessages.SubmitResponse;
import io.printfarm.service.OrderGatewayService;
import lombok.RequiredArgsConstructor;
import org.springframework.ws.server.endpoint.annotation.Endpoint;
import org.springframework.ws.server.endpoint.annotation.PayloadRoot;
import org.springframework.ws.server.endpoint.annotation.RequestPayload;
import org.springframework.ws.server.endpoint.annotation.ResponsePayload;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import static io.printfarm.model.soap.orders.OrderMessages.NAMESPACE;

@Endpoint
@RequiredArgsConstructor
public class OrderEndpoint {

    private final OrderGatewayService orders;

    @PayloadRoot(namespace = NAMESPACE, localPart = "SubmitPrintOrderRequest")
    @ResponsePayload
    public SubmitResponse submit(@RequestPayload SubmitRequest request) {
        var command = new OrderCommand(
                request.source, request.externalId, request.model, request.material, request.color,
                Integer.parseInt(request.quantity.trim()), Instant.parse(request.dueAt.trim()), request.urgent);
        return new SubmitResponse(orders.submit(command).toString());
    }

    @PayloadRoot(namespace = NAMESPACE, localPart = "GetOrderStatusRequest")
    @ResponsePayload
    public StatusResponse get(@RequestPayload StatusRequest request) {
        var status = orders.get(UUID.fromString(request.id));
        return new StatusResponse(status.id().toString(), status.state(), status.accepted(),
                status.remaining(), Objects.toString(status.forecast(), null));
    }
}
