package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PrinterEvent;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.PrinterEventKind;
import io.printfarm.repository.TelemetryRepository;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
public class TelemetryService {

    private static final Duration MAX_PERIOD = Duration.ofDays(7);
    private static final int MAX_LIMIT = 500;
    private static final Instant END_OF_RANGE = Instant.parse("+10000-01-01T00:00:00Z");

    private final TelemetryRepository repository;
    private final ApplicationEventPublisher publisher;
    private final Validator validator;
    private final FarmMetrics meters;

    public void accept(PrinterEvent event) {
        if (!isValid(event)) {
            meters.rejected("validation");
            throw new ValidationException("Invalid printer event");
        }
        saveEvent(event);
        // On redelivery the domain listener must also verify attemptId and sequence.
        publisher.publishEvent(event);
        meters.processed(event.kind().name());
    }

    private void saveEvent(PrinterEvent event) {
        try {
            repository.save(event);
        } catch (ApplicationException failure) {
            if (failure.getErrorCode() == ErrorCode.EVENT_CONFLICT) {
                meters.rejected("conflict");
            }
            throw failure;
        }
    }

    public List<PrinterEvent> history(String printerId,
                                      Instant from,
                                      Instant to,
                                      int limit) {
        validateHistoryRequest(printerId, from, to, limit);
        var firstDay = LocalDate.ofInstant(from, ZoneOffset.UTC);
        var day = LocalDate.ofInstant(to.minusMillis(1), ZoneOffset.UTC);
        List<PrinterEvent> result = new ArrayList<>(limit);
        while (!day.isBefore(firstDay) && result.size() < limit) {
            result.addAll(repository.findByDay(printerId, day, from, to, limit - result.size()));
            day = day.minusDays(1);
        }
        return List.copyOf(result);
    }

    private void validateHistoryRequest(String printerId,
                                        Instant from,
                                        Instant to,
                                        int limit) {
        if (printerId == null || printerId.isBlank() || printerId.length() > 80 || limit < 1 || limit > MAX_LIMIT) {
            throw new ValidationException("Provide a printer ID and a limit between 1 and 500");
        }
        if (!millisecondTime(from) || !millisecondTime(to) || !from.isBefore(to)
                || Duration.between(from, to).compareTo(MAX_PERIOD) > 0) {
            throw new ValidationException("Specify a range of up to seven days with millisecond precision");
        }
    }

    private boolean isValid(PrinterEvent event) {
        return event != null && validator.validate(event).isEmpty()
                && millisecondTime(event.recordedAt())
                && (event.kind() == PrinterEventKind.READING || event.attemptId() != null)
                && (event.kind() != PrinterEventKind.PROGRESS || event.progress() != null)
                && (event.nozzleC() == null || Double.isFinite(event.nozzleC()))
                && (event.bedC() == null || Double.isFinite(event.bedC()));
    }

    private boolean millisecondTime(Instant time) {
        return time != null && time.getNano() % TimeUnit.MILLISECONDS.toNanos(1) == 0
                && !time.isBefore(Instant.EPOCH) && time.isBefore(END_OF_RANGE);
    }
}
