package io.printfarm.generator;

import com.fasterxml.jackson.databind.JsonNode;
import io.printfarm.utils.JsonUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

public final class FarmDataGenerator {

    public static final String APPROVAL = """
            {"bedClear":true,"materialChecked":true}
            """;
    public static final String ORDER = """
            {"source":"shop","externalId":"purchase-012","model":"bracket-v1","material":"PLA",
             "color":"black","quantity":12,"dueAt":"2031-07-01T13:00:00Z","urgent":false}
            """;
    public static final String SOAP_ORDER = """
            <p:SubmitPrintOrderRequest>
                <p:source>shop</p:source><p:externalId>purchase-012</p:externalId>
                <p:model>bracket-v1</p:model><p:material>PLA</p:material><p:color>black</p:color>
                <p:quantity>12</p:quantity><p:dueAt>2031-07-01T13:00:00Z</p:dueAt><p:urgent>false</p:urgent>
            </p:SubmitPrintOrderRequest>
            """;

    private FarmDataGenerator() {
    }

    public static String confirm(JsonNode preview) {
        return JsonUtils.serialiseToJson(Map.of("revision", preview.path("revision"),
                "anchor", preview.path("anchor"), "algorithm", preview.path("algorithm")));
    }

    public static String reading(Instant time,
                                 int sequence) {
        return JsonUtils.serialiseToJson(Map.of(
                "version", 1, "source", "gateway", "eventId", UUID.randomUUID(), "printerId", "P1",
                "sequence", sequence, "recordedAt", time, "kind", "READING", "nozzleC", 205.5));
    }

    public static String completed(UUID id) {
        return JsonUtils.serialiseToJson(Map.of(
                "version", 1, "source", "gateway", "eventId", UUID.randomUUID(), "printerId", "P1",
                "attemptId", id, "sequence", 2, "recordedAt", Instant.now().truncatedTo(ChronoUnit.MILLIS),
                "kind", "COMPLETED"));
    }

    public static String action(UUID id,
                                String operation) {
        return "attempts/" + id + "/" + operation;
    }
}
