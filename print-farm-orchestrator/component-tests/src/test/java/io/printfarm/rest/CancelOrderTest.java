package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class CancelOrderTest extends FarmComponentTest {

    @Test
    void cancelsAQueuedOrderAndPublishesAnEvent() {
        //given
        var id = db.order(12);

        //when
        var response = api.post("orders/" + id + "/cancel");

        //then
        assertThat(json(response, 200).path("state").asText()).isEqualTo("CANCELLED");
        kafka.expectOrderEvent(ordersTopic(), id, "ORDER_CANCELLED");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order WHERE id = ? AND cancelled", id)).isOne();
    }
}
