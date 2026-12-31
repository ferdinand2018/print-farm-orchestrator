package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.Attempt;
import io.printfarm.model.PlanAssignment;
import io.printfarm.model.PlanInput;
import io.printfarm.model.PlanResult;
import io.printfarm.model.PlanSnapshot;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.Stage;
import io.printfarm.repository.AttemptRepository;
import io.printfarm.repository.PlanSnapshotRepository;
import io.printfarm.repository.PrintOrderRepository;
import io.printfarm.repository.PrintProfileRepository;
import io.printfarm.repository.PrinterRepository;
import io.printfarm.repository.ScheduleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static io.printfarm.constants.FarmConstants.PLAN_CONFIRMED;

@Service
@RequiredArgsConstructor
public class PlanStoreService {

    private final PrintOrderRepository orders;
    private final PrinterRepository printers;
    private final PrintProfileRepository profiles;
    private final AttemptRepository attempts;
    private final ScheduleRepository schedules;
    private final OutboxService outbox;
    private final PlanSnapshotRepository snapshots;

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PlanInput snapshot(Instant anchor) {
        var schedule = schedules.findById(1)
                .orElseThrow(() -> new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR));
        var fixed = attempts.findAllByStateIn(EnumSet.range(Stage.RESERVING, Stage.SETTLING));
        return new PlanInput(schedule.getRevision(), anchor, printers.findAll(), profiles.findAll(),
                orders.findAllByCancelledFalse(), fixed);
    }

    @Transactional
    public List<Attempt> confirm(PlanInput input,
                                 PlanResult result,
                                 String algorithm,
                                 byte[] snapshot) {
        var schedule = schedules.acquire();
        if (schedule.getRevision() != input.revision()) {
            throw new ApplicationException(ErrorCode.PLAN_VERSION_CONFLICT);
        }
        cancelPreviousPlan();
        schedule.changed();
        var revision = schedule.getRevision();
        snapshots.save(new PlanSnapshot(revision, algorithm, Instant.now(), snapshot));
        updateOrders(result, Map.of("revision", revision, "algorithm", algorithm, "anchor", input.anchor()));
        return attempts.saveAll(result.slots().stream().map(this::toAttempt).toList());
    }

    private void cancelPreviousPlan() {
        attempts.findAllByStateIn(List.of(Stage.PLANNED)).forEach(attempt -> attempt.setState(Stage.CANCELLED));
        // Free the old exclusion ranges before inserting replacement slots.
        attempts.flush();
    }

    private void updateOrders(PlanResult result, Map<String, Object> details) {
        for (var order : orders.findAllByCancelledFalse()) {
            if (order.getAccepted() < order.getQuantity()) {
                order.setReason(result.reasons().get(order.getId()));
                outbox.record(order.getId(), PLAN_CONFIRMED, details);
            }
        }
    }

    private Attempt toAttempt(PlanAssignment slot) {
        return Attempt.builder()
                .id(UUID.randomUUID())
                .orderId(slot.orderId())
                .printerId(slot.printer().getId())
                .profileId(slot.profile().getId())
                .fileName(slot.profile().getFileName())
                .pieces(slot.profile().getPieces())
                .spoolId(slot.printer().getSpoolId())
                .grams(slot.profile().getGrams())
                .state(Stage.PLANNED)
                .lastSequence(-1)
                .startAt(slot.start())
                .endAt(slot.end())
                .build();
    }
}
