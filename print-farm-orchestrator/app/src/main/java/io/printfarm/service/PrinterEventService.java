package io.printfarm.service;

import io.printfarm.model.Attempt;
import io.printfarm.model.PrinterEvent;
import io.printfarm.model.Schedule;
import io.printfarm.model.enums.PrinterEventKind;
import io.printfarm.model.enums.Stage;
import io.printfarm.repository.AttemptRepository;
import io.printfarm.repository.PrinterRepository;
import io.printfarm.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class PrinterEventService {

    private static final int MAX_CLOCK_SKEW_SECONDS = 30;

    private final PrinterRepository printers;
    private final ScheduleRepository schedules;
    private final AttemptRepository attempts;
    private final OutboxService outbox;

    @EventListener
    @Transactional
    public void consume(PrinterEvent event) {
        if (event.recordedAt().isAfter(Instant.now().plusSeconds(MAX_CLOCK_SKEW_SECONDS))) {
            return;
        }
        if (event.kind() == PrinterEventKind.READING || event.attemptId() == null) {
            printers.heartbeat(event.printerId(), event.recordedAt());
            return;
        }
        // Match FleetService's lock order when changing both the schedule and the printer.
        var schedule = schedules.acquire();
        printers.heartbeat(event.printerId(), event.recordedAt());
        attempts.findById(event.attemptId())
                .filter(attempt -> canApply(attempt, event))
                .ifPresent(attempt -> apply(attempt, event, schedule));
    }

    private boolean canApply(Attempt attempt, PrinterEvent event) {
        return attempt.getPrinterId().equals(event.printerId())
                && Stage.ACTIVE.contains(attempt.getState())
                && attempt.getState() != Stage.SETTLING
                && attempt.getState() != Stage.UNLOADING
                && attempt.getLastSequence() < event.sequence()
                && (attempt.getEventSource() == null || attempt.getEventSource().equals(event.source()));
    }

    private void apply(Attempt attempt,
                       PrinterEvent event,
                       Schedule schedule) {
        attempt.setEventSource(event.source());
        attempt.setLastSequence(event.sequence());
        switch (event.kind()) {
            case STARTED, PROGRESS -> recordProgress(attempt, event.progress());
            case COMPLETED, FAILED, STOPPED -> {
                schedule.changed();
                finishPrinting(attempt, event.kind());
            }
            case READING -> { }
        }
    }

    private void recordProgress(Attempt attempt, Integer progress) {
        attempt.setState(Stage.PRINTING);
        if (progress != null) {
            attempt.setProgress(Math.max(attempt.getProgress(), progress));
        }
    }

    private void finishPrinting(Attempt attempt, PrinterEventKind kind) {
        attempt.setState(Stage.UNLOADING);
        if (kind == PrinterEventKind.COMPLETED) {
            attempt.setProgress(100);
        }
        outbox.record(attempt.getOrderId(), kind.name(), attempt.getId());
    }
}
