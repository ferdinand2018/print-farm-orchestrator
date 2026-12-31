package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ListPrintersTest extends FarmComponentTest {

    @Test
    void listsRegisteredPrinters() {
        //given
        seedFarm();

        //when
        var response = api.get("printers");

        //then
        var items = json(response, 200);
        assertThat(items.findValuesAsText("id")).containsExactlyInAnyOrder("P1", "P2");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM printer")).isEqualTo(2);
    }
}
