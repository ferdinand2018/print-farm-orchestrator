package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class SetAvailabilityTest extends FarmComponentTest {

    @Test
    void removesAnOfflinePrinterFromTheAvailableFleet() {
        //given
        seedFarm();

        //when
        var response = api.post("printers/P1/availability", Map.of("online", false));

        //then
        var printer = json(response, 200);
        assertThat(printer.path("id").asText()).isEqualTo("P1");
        assertThat(printer.path("online").asBoolean(true)).isFalse();
        wiremock.verifyNoCalls();
        assertThat(db.value("SELECT id FROM printer WHERE online")).isEqualTo("P2");
    }
}
