package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import io.printfarm.support.IsolatedApplication;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;

import static io.printfarm.generator.FarmDataGenerator.reading;
import static io.printfarm.utils.TestMatcher.status;
import static org.assertj.core.api.Assertions.assertThat;

class SimulateTelemetryTest extends FarmComponentTest {

    @Override
    protected Map<String, String> properties() {
        return Map.of("app.telemetry.enabled", "false", "app.demo.enabled", "true");
    }

    @IsolatedApplication
    @Test
    void updatesTheHeartbeatOfTheSimulatedPrinter() {
        //given
        seedFarm();
        db.execute("UPDATE printer SET last_seen = null WHERE id = 'P1'");
        var event = reading(Instant.now().truncatedTo(ChronoUnit.MILLIS), 1);

        //when
        var response = api.post("telemetry/simulate", event);

        //then
        status(response, 204);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM printer WHERE id = 'P1' AND last_seen IS NOT NULL")).isOne();
    }
}
