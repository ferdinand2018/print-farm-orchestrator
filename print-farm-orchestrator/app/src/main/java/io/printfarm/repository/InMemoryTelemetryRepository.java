package io.printfarm.repository;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.PrinterEvent;
import io.printfarm.model.enums.ErrorCode;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

@Repository
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "false", matchIfMissing = true)
class InMemoryTelemetryRepository implements TelemetryRepository {

    private static final int MAX_EVENTS = 10_000;
    private static final Comparator<PrinterEvent> NEWEST_FIRST = Comparator.comparing(PrinterEvent::recordedAt)
            .reversed().thenComparing(PrinterEvent::source).thenComparing(event -> event.eventId().toString());

    private final LinkedHashMap<EventKey, PrinterEvent> history = new LinkedHashMap<>();

    @Override
    public synchronized void save(PrinterEvent event) {
        var key = new EventKey(event.source(), event.eventId());
        PrinterEvent saved = history.putIfAbsent(key, event);
        if (saved != null && !saved.equals(event)) {
            throw new ApplicationException(ErrorCode.EVENT_CONFLICT);
        }
        if (history.size() > MAX_EVENTS) {
            history.pollFirstEntry();
        }
    }

    @Override
    public synchronized List<PrinterEvent> findByDay(String printerId,
                                                     LocalDate day,
                                                     Instant from,
                                                     Instant to,
                                                     int limit) {
        return history.values().stream()
                .filter(event -> event.printerId().equals(printerId))
                .filter(event -> LocalDate.ofInstant(event.recordedAt(), ZoneOffset.UTC).equals(day))
                .filter(event -> !event.recordedAt().isBefore(from) && event.recordedAt().isBefore(to))
                .sorted(NEWEST_FIRST)
                .limit(limit)
                .toList();
    }

    private record EventKey(String source, UUID eventId) {
    }
}
