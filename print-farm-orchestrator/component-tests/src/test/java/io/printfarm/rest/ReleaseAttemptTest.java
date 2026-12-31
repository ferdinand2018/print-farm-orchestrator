package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.generator.FarmDataGenerator.action;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ReleaseAttemptTest extends FarmComponentTest {

    @Test
    void releasesUnusedMaterialAndCancelsTheAttempt() {
        //given
        seedFarm();
        var id = db.attempt("READY");
        wiremock.warehouse(id, "RELEASE", "<state>RELEASED</state><usedGrams>0</usedGrams>");

        //when
        var response = api.post(action(id, "release"));

        //then
        assertThat(json(response, 200).path("state").asText()).isEqualTo("CANCELLED");
        wiremock.verifyWarehouse(id, "RELEASE", 1);
        assertThat(db.attemptState(id)).isEqualTo("CANCELLED");
    }
}
