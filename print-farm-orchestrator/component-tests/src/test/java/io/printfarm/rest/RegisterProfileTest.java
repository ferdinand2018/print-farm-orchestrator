package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class RegisterProfileTest extends FarmComponentTest {

    @Test
    void persistsThePreparedGcodeFileAndMaterialRequirements() {
        //given
        var profile = """
                {"id":"B01","model":"bracket-v1","kind":"FDM","widthMm":50,"depthMm":50,"heightMm":20,
                 "nozzleMicrons":400,"material":"PLA","pieces":1,"grams":20,"durationMinutes":10,
                 "fileName":"bracket-1.gcode"}
                """;

        //when
        var response = api.post("profiles", profile);

        //then
        var stored = json(response, 201);
        assertThat(stored.path("id").asText()).isEqualTo("B01");
        assertThat(stored.path("grams").asInt()).isEqualTo(20);
        wiremock.verifyNoCalls();
        assertThat(db.value("SELECT file_name FROM print_profile WHERE id = 'B01'")).isEqualTo("bracket-1.gcode");
    }
}
