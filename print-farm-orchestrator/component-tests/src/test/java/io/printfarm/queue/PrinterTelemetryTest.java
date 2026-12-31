package io.printfarm.queue;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static io.printfarm.generator.FarmDataGenerator.reading;
import static org.assertj.core.api.Assertions.assertThat;

class PrinterTelemetryTest extends FarmComponentTest {

    @Test
    void deduplicatesMeasurementsAndQuarantinesOnlyCorruptAndConflictingRecords() throws Exception {
        //given
        var time = Instant.parse("2026-02-12T15:00:00Z");
        var first = reading(time, 1);
        var next = reading(time.plusMillis(1), 2);
        var malformed = "{broken";
        var conflicting = first.replace("205.5", "212.5");

        //when
        kafka.publish(readingsTopic(), "P1", first, first, malformed, next, conflicting);

        //then
        var rejected = kafka.read(readingsTopic() + ".DLT", "P1", 2);
        assertThat(rejected).containsExactly(malformed, conflicting);
        wiremock.verifyNoCalls();
        assertThat(historySize()).isEqualTo(2);
        var query = "SELECT count(*) FROM " + keyspace() + ".printer_event_identity";
        assertThat(cassandra().execute(query).one().getLong(0)).isEqualTo(2);
    }
}
