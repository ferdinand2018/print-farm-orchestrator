package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import io.printfarm.support.IsolatedApplication;
import org.junit.jupiter.api.Test;

import static io.printfarm.generator.FarmDataGenerator.action;
import static io.printfarm.utils.TestMatcher.error;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ReserveAttemptTest extends FarmComponentTest {

    @Test
    void reservesMaterialOnceDespiteRepeatedRequests() {
        //given
        seedFarm();
        var id = db.attempt("PLANNED");
        wiremock.warehouse(id, "RESERVE",
                "<state>RESERVED</state><spoolId>S1</spoolId><reservedGrams>200</reservedGrams>");

        //when
        var first = api.post(action(id, "reserve"));
        var repeated = api.post(action(id, "reserve"));

        //then
        assertThat(json(first, 200).path("state").asText()).isEqualTo("READY");
        assertThat(json(repeated, 200)).isEqualTo(json(first, 200));
        wiremock.verifyWarehouse(id, "RESERVE", 1);
        assertThat(db.attemptState(id)).isEqualTo("READY");
        db.verifyTransitions(id, "RESERVING", "READY");
    }

    @IsolatedApplication
    @Test
    void retainsTheReservationForReconciliationAfterThreeSoapFailures() {
        //given
        seedFarm();
        var id = db.attempt("PLANNED");
        wiremock.warehouseFailure(503);

        //when
        var response = api.post(action(id, "reserve"));

        //then
        error(response, 503, "SERVICE_UNAVAILABLE", 1503);
        wiremock.verifyWarehouse(id, "RESERVE", 3);
        assertThat(db.attemptState(id)).isEqualTo("RESERVING");
        assertThat(db.value("""
                SELECT payload FROM outbox_event WHERE destination = 'warehouse' AND event_type = 'RESERVE'
                AND delivery_state = 'REVIEW' AND http_status = 503 AND attempt_count = 3
                """)).contains(id.toString(), "RESERVE", "S1");
    }
}
