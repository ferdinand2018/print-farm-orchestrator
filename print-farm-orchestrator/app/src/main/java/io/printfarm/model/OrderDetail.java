package io.printfarm.model;

import java.util.List;

public record OrderDetail(OrderStatus status,
                          List<Attempt> history,
                          String reason) {
}
