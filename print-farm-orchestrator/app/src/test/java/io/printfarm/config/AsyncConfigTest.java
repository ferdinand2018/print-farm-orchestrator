package io.printfarm.config;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static io.printfarm.constants.LogFields.ORDER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AsyncConfigTest {

    private static final String TRACE = "a1234567890123456789012345678901";

    @Test
    void threeParallelRequestsKeepTheSameTraceAndMdc() {
        var config = new AsyncConfig();
        try (var workers = config.ioWorkers()) {
            var executor = config.ioExecutor(workers, config.copyMdcTaskDecorator());
            var span = Span.wrap(SpanContext.create(TRACE, "0000000000000001",
                    TraceFlags.getSampled(), TraceState.getDefault()));
            try (var scope = span.makeCurrent(); var ignored = MDC.putCloseable(ORDER_ID, "order-42")) {
                var futures = IntStream.range(0, 3).mapToObj(i -> CompletableFuture.supplyAsync(
                        () -> Span.current().getSpanContext().getTraceId() + "/" + MDC.get(ORDER_ID), executor)).toList();
                assertThat(futures).extracting(CompletableFuture::join).containsOnly(TRACE + "/order-42");
            }
        }
    }

    @Test
    void failedCompletionRestoresOriginalWorkerContext() throws Exception {
        var decorator = new AsyncConfig().copyMdcTaskDecorator();
        try (var worker = Executors.newSingleThreadExecutor()) {
            worker.submit(() -> MDC.put(ORDER_ID, "previous")).get();
            Executor executor = task -> worker.execute(decorator.decorate(task));
            try (var ignored = MDC.putCloseable(ORDER_ID, "current")) {
                var failed = CompletableFuture.runAsync(() -> {
                    throw new IllegalStateException(MDC.get(ORDER_ID));
                }, executor);
                assertThatThrownBy(failed::join).hasRootCauseMessage("current");
            }
            assertThat(worker.submit(() -> MDC.get(ORDER_ID)).get()).isEqualTo("previous");
        }
    }
}
