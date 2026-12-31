package io.printfarm.repository;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.printfarm.exception.ApplicationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PrinterEvent;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.PrinterEventKind;
import io.printfarm.service.TelemetryService;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TelemetryServiceTest {

    private static final Instant MIDNIGHT = Instant.parse("2026-01-02T00:00:00Z");
    private static final ValidatorFactory VALIDATORS = Validation.buildDefaultValidatorFactory();

    private final List<Object> published = new ArrayList<>();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final TelemetryService service = new TelemetryService(
            new InMemoryTelemetryRepository(), published::add, VALIDATORS.getValidator(), new FarmMetrics(meters));

    @AfterAll
    static void close() {
        VALIDATORS.close();
    }

    @Test
    void readsNewestAcrossMidnightAndLimitsTheCombinedResult() {
        var before = reading("P1", MIDNIGHT.minusMillis(1));
        var midnight = reading("P1", MIDNIGHT);
        var after = reading("P1", MIDNIGHT.plusMillis(1));
        service.accept(after);
        service.accept(midnight);
        service.accept(before);
        service.accept(reading("P2", MIDNIGHT));

        assertThat(service.history("P1", before.recordedAt(), after.recordedAt(), 50))
                .containsExactly(midnight, before);
        assertThat(service.history("P1", before.recordedAt(), MIDNIGHT.plusSeconds(1), 2))
                .containsExactly(after, midnight);
        assertThat(service.history("P1", before.recordedAt(), MIDNIGHT, 1)).containsExactly(before);
    }

    @Test
    void repeatDeliveryRepublishesButDoesNotDuplicateHistory() {
        PrinterEvent first = reading("P1", MIDNIGHT);
        service.accept(first);
        service.accept(first);
        var conflict = new PrinterEvent(first.version(), first.source(), first.eventId(), "P2", null,
                3, MIDNIGHT, PrinterEventKind.READING, null, 199.0, 63.0);

        assertThatThrownBy(() -> service.accept(conflict))
                .isInstanceOfSatisfying(ApplicationException.class, failure ->
                        assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.EVENT_CONFLICT));
        assertThat(service.history("P1", MIDNIGHT, MIDNIGHT.plusMillis(1), 10)).containsExactly(first);
        assertThat(published).containsExactly(first, first);
        assertThat(meters.get("print.farm.telemetry.rejected").tag("reason", "conflict").counter().count())
                .isEqualTo(1);
    }

    @Test
    void rejectsEmptyRangeExcessiveLimitOrMoreThanSevenDays() {
        assertThatThrownBy(() -> service.history("P1", MIDNIGHT, MIDNIGHT, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.history("P1", MIDNIGHT, MIDNIGHT.plusSeconds(1), 501))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.history("P1", MIDNIGHT, MIDNIGHT.plus(8, ChronoUnit.DAYS), 10))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsLostAttemptMissingProgressAndSubMillisecondTimestamps() {
        var noAttempt = new PrinterEvent(1, "gateway", UUID.randomUUID(), "P1", null,
                1, MIDNIGHT, PrinterEventKind.COMPLETED, 100, null, null);
        var noProgress = new PrinterEvent(1, "gateway", UUID.randomUUID(), "P1", UUID.randomUUID(),
                2, MIDNIGHT, PrinterEventKind.PROGRESS, null, null, null);

        for (var invalid : List.of(noAttempt, noProgress, reading("P1", MIDNIGHT.plusNanos(1)))) {
            assertThatThrownBy(() -> service.accept(invalid)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(published).isEmpty();
    }

    private PrinterEvent reading(String printerId, Instant when) {
        return new PrinterEvent(1, "gateway", UUID.randomUUID(), printerId, null, 1, when,
                PrinterEventKind.READING, null, 215.5, 61.5);
    }
}
