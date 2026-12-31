package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.generator.FarmDataGenerator.action;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ReconcileAttemptTest extends FarmComponentTest {

    @Test
    void identifiesTheActiveFileWithoutStartingAnotherJob() {
        //given
        seedFarm();
        var id = db.attempt("UNKNOWN");
        wiremock.printerState("Printing");

        //when
        var response = api.post(action(id, "reconcile"));

        //then
        assertThat(json(response, 200).path("state").asText()).isEqualTo("PRINTING");
        wiremock.verifyLookup(1, 0);
        wiremock.verifyNoLaunch();
        assertThat(db.attemptState(id)).isEqualTo("PRINTING");
    }
}
