package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.printfarm.generator.FarmDataGenerator.action;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class InspectAttemptTest extends FarmComponentTest {

    @Test
    void accountsForAcceptedPiecesAndUsedMaterialOnlyOnce() {
        //given
        seedFarm();
        var id = db.attempt("UNLOADING");
        var inspection = Map.of("accepted", 10, "usedGrams", 190, "bedClear", true);
        wiremock.warehouse(id, "SETTLE", "<state>SETTLED</state><usedGrams>190</usedGrams>");

        //when
        var first = api.post(action(id, "inspect"), inspection);
        var repeated = api.post(action(id, "inspect"), inspection);

        //then
        assertThat(json(first, 200).path("state").asText()).isEqualTo("DONE");
        assertThat(json(repeated, 200)).isEqualTo(json(first, 200));
        wiremock.verifyWarehouse(id, "SETTLE", 1);
        assertThat(db.count("SELECT accepted FROM print_order")).isEqualTo(10);
        assertThat(db.count("SELECT used_grams FROM print_attempt WHERE id = ?", id)).isEqualTo(190);
        assertThat(db.count("SELECT count(*) FROM outbox_event WHERE event_type = 'INSPECTED'")).isOne();
    }
}
