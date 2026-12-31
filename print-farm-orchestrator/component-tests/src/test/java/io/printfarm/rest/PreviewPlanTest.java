package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class PreviewPlanTest extends FarmComponentTest {

    @Test
    void distributesWorkAcrossBothPrintersWithoutReservingCapacity() {
        //given
        seedFarm();
        var id = db.order(48);

        //when
        var response = api.post("plans/preview");

        //then
        var slots = json(response, 200).path("slots");
        assertThat(slots.size()).isEqualTo(4);
        assertThat(slots.findValuesAsText("orderId")).containsOnly(id.toString());
        assertThat(slots.findValuesAsText("printerId")).containsOnly("P1", "P2");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_attempt")).isZero();
        assertThat(db.count("SELECT count(*) FROM plan_snapshot")).isZero();
    }
}
