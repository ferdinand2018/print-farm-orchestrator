package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class GetOrderTest extends FarmComponentTest {

    @Test
    void returnsTheOutstandingQuantityOfAnUnscheduledOrder() {
        //given
        var id = db.order(12);

        //when
        var response = api.get("orders/" + id);

        //then
        var order = json(response, 200);
        assertThat(order.path("id").asText()).isEqualTo(id.toString());
        assertThat(order.path("state").asText()).isEqualTo("QUEUED");
        assertThat(order.path("remaining").asInt()).isEqualTo(12);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }
}
