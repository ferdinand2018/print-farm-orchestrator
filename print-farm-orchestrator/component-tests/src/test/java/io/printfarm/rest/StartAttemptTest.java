package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import io.printfarm.support.IsolatedApplication;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static io.printfarm.generator.FarmDataGenerator.APPROVAL;
import static io.printfarm.generator.FarmDataGenerator.action;
import static io.printfarm.utils.TestMatcher.assertPartnerLog;
import static io.printfarm.utils.TestMatcher.error;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

class StartAttemptTest extends FarmComponentTest {

    @Test
    void checksBothPartnersAndStartsTheSelectedGcodeFile() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.launch(id, 204);

        //when
        var response = api.post(action(id, "start"), APPROVAL);

        //then
        assertThat(json(response, 200).path("state").asText()).isEqualTo("PRINTING");
        wiremock.verifyLookup(1, 1);
        wiremock.verifyLaunch(id);
        assertThat(db.attemptState(id)).isEqualTo("PRINTING");
        db.verifyTransitions(id, "STARTING", "PRINTING");
    }

    @IsolatedApplication
    @Test
    void opensTheCircuitAfterThreeFailedLookupsAndReplaysOnlyTheDueRequest() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.printerState("Operational");
        wiremock.material(503);

        //when
        var unavailable = api.post(action(id, "start"), APPROVAL);
        var blocked = api.post(action(id, "start"), APPROVAL);

        //then
        error(unavailable, 503, "SERVICE_UNAVAILABLE", 1503);
        error(blocked, 503, "SERVICE_UNAVAILABLE", 1503);
        wiremock.verifyLookup(2, 3);
        wiremock.verifyNoLaunch();
        assertThat(db.attemptState(id)).isEqualTo("READY");
        assertThat(db.count("""
                SELECT count(*) FROM outbox_event WHERE destination = 'catalog' AND delivery_state = 'PENDING'
                    AND event_type = 'MATERIAL_LOOKUP' AND http_status = 503 AND attempt_count = 0
                """)).isOne();
        assertThat(db.value("""
                SELECT payload FROM outbox_event WHERE destination = 'catalog' AND delivery_state = 'PENDING'
                    AND event_type = 'MATERIAL_LOOKUP' AND http_status = 503 AND attempt_count = 3
                """)).contains("PLA");
        assertPartnerLog(applicationLog());
        verifyRecovery();
    }

    @IsolatedApplication
    @Test
    void retriesRateLimitedLookupsAndQueuesTheFailedRequest() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.printerState("Operational");
        wiremock.material(429);

        //when
        var response = api.post(action(id, "start"), APPROVAL);

        //then
        error(response, 429, "RATE_LIMIT_EXCEEDED", 1429);
        wiremock.verifyLookup(1, 3);
        wiremock.verifyNoLaunch();
        assertThat(db.attemptState(id)).isEqualTo("READY");
        assertThat(db.count("""
                SELECT count(*) FROM outbox_event WHERE destination = 'catalog'
                    AND http_status = 429 AND attempt_count = 3 AND delivery_state = 'PENDING'
                """)).isOne();
    }

    @Test
    void doesNotRetryOrQueueForbiddenLookups() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.printerState("Operational");
        wiremock.material(403);

        //when
        var response = api.post(action(id, "start"), APPROVAL);

        //then
        error(response, 502, "PARTNER_REJECTED", 1505);
        wiremock.verifyLookup(1, 1);
        wiremock.verifyNoLaunch();
        assertThat(db.attemptState(id)).isEqualTo("READY");
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }

    @IsolatedApplication
    @Test
    void keepsAnUncertainLaunchForReviewWithoutRepeatingAPhysicalAction() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.launch(id, 503);

        //when
        var response = api.post(action(id, "start"), APPROVAL);

        //then
        error(response, 503, "SERVICE_UNAVAILABLE", 1503);
        wiremock.verifyLookup(1, 1);
        wiremock.verifyLaunch(id);
        assertThat(db.attemptState(id)).isEqualTo("UNKNOWN");
        assertThat(db.value("""
                SELECT payload FROM outbox_event WHERE event_type = 'PRINTER_START' AND destination = 'printer'
                    AND delivery_state = 'REVIEW' AND attempt_count = 1 AND idempotency_key = ?
                """, id.toString())).contains("bracket-12.gcode").doesNotContain(printerKey());
    }

    private void verifyRecovery() {
        wiremock.material(200);
        // Schedule the first request after the four-second circuit breaker window.
        db.execute("""
                UPDATE outbox_event SET next_attempt_at = now() + interval '5 seconds'
                WHERE destination = 'catalog' AND attempt_count = 3
                """);
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(db.count("""
                SELECT count(*) FROM outbox_event WHERE destination = 'catalog' AND delivery_state = 'SENT'
                    AND attempt_count = 3 AND replay_count = 1 AND sent_at IS NOT NULL
                """)).isOne());
        wiremock.verifyLookup(2, 4);
        wiremock.verifyNoLaunch();
        assertThat(db.count("SELECT count(*) FROM outbox_event WHERE delivery_state = 'PENDING'")).isOne();
    }
}
