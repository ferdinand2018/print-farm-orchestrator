package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.generator.FarmDataGenerator.confirm;
import static io.printfarm.utils.TestMatcher.error;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class ConfirmPlanTest extends FarmComponentTest {

    @Test
    void persistsThePlannedAttemptAndCompressedSnapshot() throws Exception {
        //given
        seedFarm();
        var id = db.order(12);
        var preview = json(api.post("plans/preview"), 200);

        //when
        var response = api.post("plans/confirm", confirm(preview));

        //then
        var jobs = json(response, 200);
        assertThat(jobs.size()).isOne();
        assertThat(jobs.get(0).path("state").asText()).isEqualTo("PLANNED");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_attempt WHERE order_id = ?", id)).isOne();
        assertThat(db.snapshot().path("printers").size()).isEqualTo(2);
    }

    @Test
    void rejectsThePreviewWhenTheScheduleHasChanged() {
        //given
        seedFarm();
        db.order(12);
        var preview = json(api.post("plans/preview"), 200);
        db.execute("UPDATE schedule SET revision = revision + 1");

        //when
        var response = api.post("plans/confirm", confirm(preview));

        //then
        error(response, 409, "PLAN_VERSION_CONFLICT", 1409);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_attempt")).isZero();
        assertThat(db.count("SELECT count(*) FROM plan_snapshot")).isZero();
    }
}
