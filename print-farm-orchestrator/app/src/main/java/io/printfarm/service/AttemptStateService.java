package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.Attempt;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.Stage;
import io.printfarm.repository.AttemptRepository;
import io.printfarm.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;
import java.util.function.Consumer;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttemptStateService {

    private final ScheduleRepository schedules;
    private final AttemptRepository attempts;
    private final FarmMetrics metrics;
    private final OutboxService outbox;

    public Attempt get(UUID id) {
        return attempts.findById(id)
                .orElseThrow(() -> new ApplicationException(ErrorCode.ATTEMPT_NOT_FOUND));
    }

    // Commit the state and its event before the caller performs external I/O.
    @Transactional
    public Attempt update(UUID id, Consumer<Attempt> action) {
        var schedule = schedules.acquire();
        var attempt = get(id);
        Stage before = attempt.getState();
        action.accept(attempt);
        if (before != attempt.getState()) {
            schedule.changed();
            recordTransition(attempt, before);
        }
        return attempt;
    }

    private void recordTransition(Attempt attempt, Stage before) {
        var after = attempt.getState();
        outbox.record(attempt.getOrderId(), after.name(), attempt.getId());
        metrics.transition(before.name(), after.name());
        log.info("Order {} attempt {} changed from {} to {}", attempt.getOrderId(), attempt.getId(), before, after);
    }
}
