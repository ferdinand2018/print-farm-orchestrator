package io.printfarm.message;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PrinterEvent;
import io.printfarm.service.FeatureFlagsService;
import io.printfarm.service.TelemetryService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.listener.BatchListenerFailedException;
import org.springframework.mock.env.MockEnvironment;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PrinterEventListenerTest {

    private final MockEnvironment settings = new MockEnvironment();
    private final TelemetryService service = mock(TelemetryService.class);
    private final FarmMetrics metrics = new FarmMetrics(new SimpleMeterRegistry());
    private final FeatureFlagsService flags = new FeatureFlagsService(
            flag -> Optional.ofNullable(settings.getProperty("app.flags." + flag.getKey(), Integer.class)),
            Clock.systemUTC(), metrics, Duration.ofMinutes(1));
    private final PrinterEventListener listener = new PrinterEventListener(
            new PrinterEventConsumer(service, metrics, ObservationRegistry.NOOP), flags, Runnable::run);

    @Test
    void keepsPrinterOrderAcrossChunks() {
        settings.setProperty("app.flags.telemetry-batch-size", "2");
        listener.consume(List.of(message(1), message(2), message(3)));
        var captor = ArgumentCaptor.forClass(PrinterEvent.class);
        verify(service, times(3)).accept(captor.capture());
        assertThat(captor.getAllValues()).extracting(PrinterEvent::sequence).containsExactly(1L, 2L, 3L);
    }

    @Test
    void earliestFailureWinsEvenIfAnotherPrinterFailsFirst() {
        var malformed = new ConsumerRecord<>("printer.telemetry", 0, 4L, "P1", "{");
        var mismatched = new ConsumerRecord<>("printer.telemetry", 0, 3L, "P2", message(3).value());
        assertThatThrownBy(() -> listener.consume(List.of(message(1), message(2), mismatched, malformed)))
                .isInstanceOfSatisfying(BatchListenerFailedException.class, error ->
                        assertThat(error.getIndex()).isEqualTo(2));
    }

    @Test
    void doesNotProcessAPrinterBeyondItsFirstBadMessage() {
        var invalid = new ConsumerRecord<>("printer.telemetry", 0, 0L, "P1", "{");
        assertThatThrownBy(() -> listener.consume(List.of(invalid, message(2))))
                .isInstanceOfSatisfying(BatchListenerFailedException.class, error ->
                        assertThat(error.getIndex()).isZero());
        verifyNoInteractions(service);
    }

    private ConsumerRecord<String, String> message(long sequence) {
        String payload = """
                {"version":1,"source":"gateway","eventId":"%s","printerId":"P1",
                 "sequence":%d,"recordedAt":"2026-01-01T23:59:00Z","kind":"READING","nozzleC":190.5}
                """.formatted(UUID.randomUUID(), sequence);
        return new ConsumerRecord<>("printer.telemetry", 0, sequence, "P1", payload);
    }
}
