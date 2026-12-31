package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.error;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ListProfilesTest extends FarmComponentTest {

    @Test
    void listsRegisteredProfiles() {
        //given
        seedFarm();

        //when
        var response = api.get("profiles");

        //then
        var items = json(response, 200);
        assertThat(items.findValuesAsText("id")).containsExactlyInAnyOrder("B12", "B02");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_profile")).isEqualTo(2);
    }

    @Test
    void reportsAnInternalFailureWithoutLeakingDatabaseDetails() {
        //given
        db.execute("DELETE FROM schedule WHERE id = 1");

        //when
        var response = api.get("profiles");

        //then
        error(response, 500, "INTERNAL_SERVER_ERROR", 1500);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }
}
