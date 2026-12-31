package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.Attempt;
import io.printfarm.model.PlanInput;
import io.printfarm.model.PlanPreview;
import io.printfarm.model.PlanResult;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.FeatureToggles;
import io.printfarm.utils.SnapshotEncoder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static io.printfarm.constants.FarmConstants.DEADLINE_ALGORITHM;
import static io.printfarm.constants.FarmConstants.EXECUTOR_PLANNING;
import static io.printfarm.constants.FarmConstants.SLACK_ALGORITHM;

@Service
@RequiredArgsConstructor
public class PlanningService {

    private final PlanStoreService store;
    private final PlannerService planner;
    private final SnapshotEncoder snapshots;
    private final FeatureFlagsService flags;
    private final FarmMetrics metrics;

    @Qualifier(EXECUTOR_PLANNING)
    private final Executor workers;

    public PlanPreview preview() {
        var input = store.snapshot(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        String algorithm = selectedAlgorithm();
        var candidate = calculateAsync(input, algorithm);
        if (flags.enabled(FeatureToggles.SHADOW_PLANNING)) {
            String shadow = SLACK_ALGORITHM.equals(algorithm) ? DEADLINE_ALGORITHM : SLACK_ALGORITHM;
            metrics.shadowDelay(calculateAsync(input, shadow).join().delay());
        }
        return new PlanPreview(input.revision(), input.anchor(), algorithm, candidate.join());
    }

    public List<Attempt> confirm(long version,
                                 Instant anchor,
                                 String algorithm) {
        var input = verifiedSnapshot(version, anchor, algorithm);
        var result = calculate(input, algorithm);
        return store.confirm(input, result, algorithm, snapshots.compress(input));
    }

    private PlanInput verifiedSnapshot(long version,
                                       Instant anchor,
                                       String algorithm) {
        Instant now = Instant.now();
        if (anchor.isAfter(now.plusSeconds(5)) || anchor.isBefore(now.minusSeconds(300))
                || !selectedAlgorithm().equals(algorithm)) {
            throw new ApplicationException(ErrorCode.PLAN_VERSION_CONFLICT);
        }
        var input = store.snapshot(anchor);
        if (input.revision() != version) {
            throw new ApplicationException(ErrorCode.PLAN_VERSION_CONFLICT);
        }
        return input;
    }

    private CompletableFuture<PlanResult> calculateAsync(PlanInput input, String algorithm) {
        return CompletableFuture.supplyAsync(() -> calculate(input, algorithm), workers);
    }

    private PlanResult calculate(PlanInput input, String algorithm) {
        boolean bySlack = SLACK_ALGORITHM.equals(algorithm);
        var result = metrics.measurePlan(algorithm, () -> planner.calculate(input, bySlack));
        metrics.planDelay(algorithm, result.delay());
        return result;
    }

    private String selectedAlgorithm() {
        return flags.enabled(FeatureToggles.SCHEDULING_V2) ? SLACK_ALGORITHM : DEADLINE_ALGORITHM;
    }
}
