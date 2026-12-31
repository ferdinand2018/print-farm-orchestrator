package io.printfarm.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.enums.FeatureToggles;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static io.printfarm.model.enums.FeatureToggles.PAUSE_DISPATCH;
import static io.printfarm.model.enums.FeatureToggles.SCHEDULING_V2;
import static io.printfarm.model.enums.FeatureToggles.TELEMETRY_BATCH_SIZE;
import static io.printfarm.model.enums.FeatureToggles.values;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FeatureFlagsServiceTest {

    private final ToggleSourceService source = mock(ToggleSourceService.class);
    private final Clock clock = mock(Clock.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final FeatureFlagsService flags = new FeatureFlagsService(source, clock, new FarmMetrics(meters), Duration.ofSeconds(90));

    @Test
    void unavailableAtStartupUsesDefaultsUntilRecovery() {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        when(source.read(any())).thenThrow(new IllegalStateException("unavailable"));
        flags.preload();
        for (FeatureToggles flag : values()) {
            verify(source).read(flag);
        }
        assertThat(flags.enabled(PAUSE_DISPATCH)).isTrue();
        assertThat(flags.enabled(SCHEDULING_V2)).isFalse();
        assertThat(flags.batchSize()).isEqualTo(100);

        doReturn(Optional.of(false)).when(source).read(PAUSE_DISPATCH);
        assertThat(flags.enabled(PAUSE_DISPATCH)).isFalse();
    }

    @Test
    void failedReadsDoNotProlongTheLifeOfTheLastGoodValue() {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        when(source.read(PAUSE_DISPATCH)).thenReturn(Optional.of(false));
        flags.preload();

        when(source.read(PAUSE_DISPATCH)).thenReturn(Optional.empty());
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(89));
        assertThat(flags.enabled(PAUSE_DISPATCH)).isFalse();
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(90));
        assertThat(flags.enabled(PAUSE_DISPATCH)).isTrue();
        assertThat(meters.get("farm.flags.reads").tags("source", "cache", "flag", PAUSE_DISPATCH.getKey())
                .counter().count()).isEqualTo(1);
    }

    @Test
    void batchSizeRejectsInvalidValuesAndImmediatelyPicksUpChanges() {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        when(source.read(TELEMETRY_BATCH_SIZE)).thenReturn(Optional.of(501))
                .thenReturn(Optional.of(50)).thenReturn(Optional.of(true)).thenReturn(Optional.of(25));
        assertThat(flags.batchSize()).isEqualTo(100);
        assertThat(flags.batchSize()).isEqualTo(50);
        assertThat(flags.batchSize()).isEqualTo(50);
        assertThat(flags.batchSize()).isEqualTo(25);
    }
}
