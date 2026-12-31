package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static io.printfarm.generator.FarmDataGenerator.reading;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class GetTelemetryTest extends FarmComponentTest {

    @Test
    void readsMostRecentMeasurementsAcrossUtcMidnight() throws Exception {
        //given
        var midnight = Instant.parse("2026-02-13T00:00:00Z");
        kafka.publish(readingsTopic(), "P1", reading(midnight.minusMillis(1), 1), reading(midnight, 2));
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> assertThat(historySize()).isEqualTo(2));

        //when
        var response = api.get("telemetry/P1?from=2026-02-12T23:59:59Z&to=2026-02-13T00:00:01Z");

        //then
        var readings = json(response, 200);
        assertThat(readings.size()).isEqualTo(2);
        assertThat(readings.get(0).path("sequence").asLong()).isEqualTo(2);
        assertThat(readings.get(1).path("sequence").asLong()).isEqualTo(1);
        wiremock.verifyNoCalls();
        assertThat(historySize()).isEqualTo(2);
    }
}
