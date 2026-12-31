package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.FeatureToggles;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static io.printfarm.model.enums.FeatureToggles.TELEMETRY_BATCH_SIZE;

@Slf4j
@Service
public class FeatureFlagsService {

    private final ToggleSourceService source;
    private final Clock clock;
    private final Duration ttl;
    private final FarmMetrics metrics;
    private final Map<FeatureToggles, Entry> lastGood = new ConcurrentHashMap<>();

    public FeatureFlagsService(ToggleSourceService source,
                               Clock clock,
                               FarmMetrics metrics,

                               @Value("${app.flags.cache-ttl:2m}") Duration ttl) {
        this.source = source;
        this.clock = clock;
        this.ttl = ttl;
        this.metrics = metrics;
    }

    @PostConstruct
    public void preload() {
        for (FeatureToggles flag : FeatureToggles.values()) {
            value(flag);
        }
    }

    public boolean enabled(FeatureToggles toggle) {
        if (!(toggle.getDefaultValue() instanceof Boolean)) {
            throw new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
        return (boolean) value(toggle);
    }

    public int batchSize() {
        return (int) value(TELEMETRY_BATCH_SIZE);
    }

    private Object value(FeatureToggles flag) {
        var fresh = readSource(flag);
        Instant now = clock.instant();
        if (fresh.isEmpty()) {
            return fallback(flag, now);
        }
        var value = fresh.get();
        lastGood.put(flag, new Entry(value, now.plus(ttl)));
        metrics.flag(flag.getKey(), "source");
        return value;
    }

    private Optional<Object> readSource(FeatureToggles flag) {
        try {
            return source.read(flag)
                    .filter(flag.getDefaultValue().getClass()::isInstance)
                    .filter(v -> !(v instanceof Integer n) || (n >= 1 && n <= 500));
        } catch (RuntimeException unavailable) {
            log.debug("Could not evaluate flag {}", flag.getKey(), unavailable);
            return Optional.empty();
        }
    }

    private Object fallback(FeatureToggles flag, Instant now) {
        var saved = lastGood.get(flag);
        if (saved != null && now.isBefore(saved.expires())) {
            metrics.flag(flag.getKey(), "cache");
            return saved.value();
        }
        metrics.flag(flag.getKey(), "default");
        return flag.getDefaultValue();
    }

    private record Entry(Object value, Instant expires) {
    }
}
