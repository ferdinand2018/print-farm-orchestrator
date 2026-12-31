package io.printfarm.model;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.util.stream.Collectors.toMap;

public record PlanResult(List<PlanAssignment> slots, Map<UUID, String> reasons) {

    public long delay() {
        return slots.stream().collect(toMap(PlanAssignment::orderId, PlanAssignment::lateMinutes, Long::max))
                .values().stream().mapToLong(Long::longValue).sum();
    }
}
