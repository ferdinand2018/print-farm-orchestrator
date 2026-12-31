package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class RegisterPrinterTest extends FarmComponentTest {

    @Test
    void storesThePrinterWithItsAssignedSpool() {
        //given
        var printer = """
                {"id":"P3","kind":"FDM","widthMm":220,"depthMm":220,"heightMm":250,"nozzleMicrons":400,
                 "material":"PLA","color":"black","spoolId":"S3","online":true}
                """;

        //when
        var response = api.post("printers", printer);

        //then
        assertThat(json(response, 201).path("id").asText()).isEqualTo("P3");
        wiremock.verifyNoCalls();
        assertThat(db.value("SELECT spool_id FROM printer WHERE id = 'P3'")).isEqualTo("S3");
    }
}
