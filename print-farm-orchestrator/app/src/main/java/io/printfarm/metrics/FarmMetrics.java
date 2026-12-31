package io.printfarm.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

import static io.printfarm.constants.LogFields.OPERATION;
import static io.printfarm.constants.LogFields.OUTCOME;
import static io.printfarm.constants.LogFields.SYSTEM;
import static io.printfarm.constants.MetricNames.ATTEMPT_TRANSITIONS;
import static io.printfarm.constants.MetricNames.DELAY_MINUTES;
import static io.printfarm.constants.MetricNames.FLAGS_READS;
import static io.printfarm.constants.MetricNames.ORDERS_CREATED;
import static io.printfarm.constants.MetricNames.OUTBOX_OPERATIONS;
import static io.printfarm.constants.MetricNames.PARTNER_OPERATIONS;
import static io.printfarm.constants.MetricNames.PARTNER_RETRIES;
import static io.printfarm.constants.MetricNames.PARTS;
import static io.printfarm.constants.MetricNames.PLANNING;
import static io.printfarm.constants.MetricNames.REST_RESPONSES;
import static io.printfarm.constants.MetricNames.SHADOW_DELAY_MINUTES;
import static io.printfarm.constants.MetricNames.TELEMETRY_DLT;
import static io.printfarm.constants.MetricNames.TELEMETRY_PROCESSED;
import static io.printfarm.constants.MetricNames.TELEMETRY_REJECTED;

@Component
@RequiredArgsConstructor
public class FarmMetrics {

    private final MeterRegistry registry;

    public void partner(String system,
                        String operation,
                        int status,
                        int attempts,
                        String outcome) {
        registry.counter(PARTNER_OPERATIONS, SYSTEM, system, OPERATION, operation,
                "status", Integer.toString(status), OUTCOME, outcome).increment();
        registry.counter(PARTNER_RETRIES, SYSTEM, system, OPERATION, operation)
                .increment(Math.max(0, attempts - 1));
    }

    public void outbox(String system,
                       String operation,
                       String outcome) {
        registry.counter(OUTBOX_OPERATIONS, SYSTEM, system, OPERATION, operation, OUTCOME, outcome).increment();
    }

    public void response(String method, int status) {
        registry.counter(REST_RESPONSES, OPERATION, method, "status", Integer.toString(status)).increment();
    }

    public void orderCreated() {
        registry.counter(ORDERS_CREATED).increment();
    }

    public void inspection(int accepted, int rejected) {
        registry.counter(PARTS, "result", "accepted").increment(accepted);
        registry.counter(PARTS, "result", "rejected").increment(rejected);
    }

    public void transition(String from, String to) {
        registry.counter(ATTEMPT_TRANSITIONS, "from", from, "to", to).increment();
    }

    public void flag(String key, String source) {
        registry.counter(FLAGS_READS, "flag", key, "source", source).increment();
    }

    public void shadowDelay(long minutes) {
        registry.summary(SHADOW_DELAY_MINUTES).record(minutes);
    }

    public <T> T measurePlan(String algorithm, Supplier<T> operation) {
        return registry.timer(PLANNING, "algorithm", algorithm).record(operation);
    }

    public void planDelay(String algorithm, long minutes) {
        registry.summary(DELAY_MINUTES, "algorithm", algorithm).record(minutes);
    }

    public void rejected(String reason) {
        registry.counter(TELEMETRY_REJECTED, "reason", reason).increment();
    }

    public void processed(String kind) {
        registry.counter(TELEMETRY_PROCESSED, "kind", kind).increment();
    }

    public void deadLetter() {
        registry.counter(TELEMETRY_DLT).increment();
    }
}
