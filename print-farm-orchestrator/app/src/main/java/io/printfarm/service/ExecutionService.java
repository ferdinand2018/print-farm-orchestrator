package io.printfarm.service;

import io.printfarm.clients.Equipment;
import io.printfarm.clients.Warehouse;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.Attempt;
import io.printfarm.model.PrintOrder;
import io.printfarm.model.Printer;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.FeatureToggles;
import io.printfarm.model.enums.Stage;
import io.printfarm.repository.AttemptRepository;
import io.printfarm.repository.PrintOrderRepository;
import io.printfarm.repository.PrinterRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

import static io.printfarm.constants.FarmConstants.INSPECTED;
import static io.printfarm.constants.FarmConstants.ORDER_COMPLETED;

@Service
@RequiredArgsConstructor
public class ExecutionService {

    private static final int HEARTBEAT_TIMEOUT_SECONDS = 120;

    private final AttemptStateService states;
    private final AttemptRepository attempts;
    private final PrinterRepository printers;
    private final PrintOrderRepository orders;
    private final Warehouse warehouse;
    private final Equipment equipment;
    private final FeatureFlagsService flags;
    private final FarmMetrics metrics;
    private final OutboxService outbox;

    @Value("${app.telemetry.enabled}")
    private boolean requireHeartbeat;

    public Attempt reserve(UUID id) {
        var attempt = states.update(id, this::beginReservation);
        if (attempt.getState() == Stage.READY) {
            return attempt;
        }
        boolean reserved = warehouse.reserve(id, attempt.getSpoolId(), attempt.getGrams());
        var result = states.update(id, current -> finishReservation(current, reserved));
        require(reserved);
        return result;
    }

    private void beginReservation(Attempt attempt) {
        if (attempt.getState() == Stage.READY) {
            return;
        }
        require(attempt.getState() == Stage.PLANNED || attempt.getState() == Stage.RESERVING);
        require(printerFor(attempt).isOnline());
        attempt.setState(Stage.RESERVING);
    }

    private void finishReservation(Attempt attempt, boolean reserved) {
        if (attempt.getState() == Stage.RESERVING) {
            attempt.setState(reserved ? Stage.READY : Stage.PLANNED);
            orderFor(attempt).setReason(reserved ? null : "Insufficient material");
        }
    }

    public Attempt start(UUID id,
                         boolean clear,
                         boolean materialChecked) {
        if (!clear || !materialChecked) {
            throw new ValidationException("Confirm that the bed is clear and the material has been checked");
        }
        checkAvailability(states.get(id));
        var attempt = states.update(id, this::beginStart);
        try {
            equipment.start(attempt.getPrinterId(), attempt.getFileName(), id);
        } catch (RuntimeException failure) {
            finishStart(id, Stage.UNKNOWN);
            throw failure;
        }
        return finishStart(id, Stage.PRINTING);
    }

    private void checkAvailability(Attempt attempt) {
        require(attempt.getState() == Stage.READY && !flags.enabled(FeatureToggles.PAUSE_DISPATCH));
        var printer = printerFor(attempt);
        require(equipment.available(printer.getId(), printer.getMaterial()));
        require(!flags.enabled(FeatureToggles.PAUSE_DISPATCH));
    }

    private void beginStart(Attempt attempt) {
        require(attempt.getState() == Stage.READY);
        var printer = printerFor(attempt);
        require(printer.isOnline() && printer.getSpoolId().equals(attempt.getSpoolId()));
        require(!requireHeartbeat || hasRecentHeartbeat(printer));
        require(isNextInQueue(attempt));
        attempt.setState(Stage.STARTING);
    }

    private boolean hasRecentHeartbeat(Printer printer) {
        return printer.getLastSeen() != null
                && printer.getLastSeen().isAfter(Instant.now().minusSeconds(HEARTBEAT_TIMEOUT_SECONDS));
    }

    private boolean isNextInQueue(Attempt attempt) {
        return attempts.findAllByPrinterIdAndStateIn(attempt.getPrinterId(), Stage.OPEN).stream()
                .noneMatch(other -> Stage.ACTIVE.contains(other.getState())
                        || other.getStartAt().isBefore(attempt.getStartAt()));
    }

    // Telemetry can arrive while the start request is still in flight.
    private Attempt finishStart(UUID id, Stage result) {
        return states.update(id, attempt -> {
            if (attempt.getState() == Stage.STARTING) {
                attempt.setState(result);
            }
        });
    }

    public Attempt reconcile(UUID id) {
        var attempt = states.get(id);
        requireUncertainStart(attempt);
        String currentFile = equipment.currentFile(attempt.getPrinterId());
        return states.update(id, current -> {
            requireUncertainStart(current);
            current.setState(current.getFileName().equals(currentFile) ? Stage.PRINTING : Stage.UNKNOWN);
        });
    }

    private void requireUncertainStart(Attempt attempt) {
        require(attempt.getState() == Stage.STARTING || attempt.getState() == Stage.UNKNOWN);
    }

    public Attempt inspect(UUID id,
                           int accepted,
                           int grams,
                           boolean clear) {
        var inspection = new Inspection(accepted, grams, clear);
        var attempt = states.update(id, current -> beginInspection(current, inspection));
        if (attempt.getState() == Stage.DONE) {
            return attempt;
        }
        warehouse.settle(id, grams);
        return states.update(id, this::finishInspection);
    }

    private void beginInspection(Attempt attempt, Inspection inspection) {
        inspection.validate(attempt);
        if (attempt.getState() == Stage.DONE || attempt.getState() == Stage.SETTLING) {
            require(attempt.getAccepted() == inspection.accepted() && attempt.getUsedGrams() == inspection.grams());
            return;
        }
        require(attempt.getState() == Stage.UNLOADING);
        attempt.setAccepted(inspection.accepted());
        attempt.setUsedGrams(inspection.grams());
        attempt.setState(Stage.SETTLING);
    }

    private void finishInspection(Attempt attempt) {
        if (attempt.getState() == Stage.DONE) {
            return;
        }
        require(attempt.getState() == Stage.SETTLING);
        var order = orderFor(attempt);
        int accepted = attempt.getAccepted();
        order.setAccepted(order.getAccepted() + accepted);
        attempt.setState(Stage.DONE);
        metrics.inspection(accepted, attempt.getPieces() - accepted);
        String event = order.getAccepted() == order.getQuantity() ? ORDER_COMPLETED : INSPECTED;
        outbox.record(order.getId(), event, attempt.getId());
    }

    public Attempt release(UUID id) {
        var attempt = states.update(id, this::beginRelease);
        if (attempt.getState() == Stage.CANCELLED) {
            return attempt;
        }
        warehouse.settle(id, 0);
        return states.update(id, current -> {
            require(current.getState() == Stage.RELEASING || current.getState() == Stage.CANCELLED);
            current.setState(Stage.CANCELLED);
        });
    }

    private void beginRelease(Attempt attempt) {
        if (attempt.getState() == Stage.READY) {
            attempt.setState(Stage.RELEASING);
        } else {
            require(attempt.getState() == Stage.RELEASING || attempt.getState() == Stage.CANCELLED);
        }
    }

    private Printer printerFor(Attempt attempt) {
        return printers.findById(attempt.getPrinterId())
                .orElseThrow(() -> new ApplicationException(ErrorCode.PRINTER_NOT_FOUND));
    }

    private PrintOrder orderFor(Attempt attempt) {
        return orders.findById(attempt.getOrderId())
                .orElseThrow(() -> new ApplicationException(ErrorCode.ORDER_NOT_FOUND));
    }

    private static void require(boolean valid) {
        if (!valid) {
            throw new ApplicationException(ErrorCode.INVALID_ATTEMPT_STATE);
        }
    }

    private record Inspection(int accepted,
                              int grams,
                              boolean clear) {

        void validate(Attempt attempt) {
            if (!clear || grams < 0 || grams > attempt.getGrams() || accepted < 0 || accepted > attempt.getPieces()) {
                throw new ValidationException("Invalid inspection values or uncleared printer bed");
            }
        }
    }
}
