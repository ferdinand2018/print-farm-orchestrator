package io.printfarm.rest;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.printfarm.generator.FarmDataGenerator.ORDER;
import static io.printfarm.utils.TestMatcher.error;
import static io.printfarm.utils.TestMatcher.json;
import static org.assertj.core.api.Assertions.assertThat;

class SubmitOrderTest extends FarmComponentTest {

    @Test
    void submitsEachExternalOrderOnlyOnce() {
        //given
        var request = ORDER;

        //when
        var created = api.post("orders", request);
        var duplicate = api.post("orders", request);

        //then
        var order = json(created, 202);
        var id = UUID.fromString(order.path("id").asText());
        assertThat(order.path("state").asText()).isEqualTo("QUEUED");
        assertThat(json(duplicate, 202)).isEqualTo(order);
        kafka.expectOrderEvent(ordersTopic(), id, "ORDER_CREATED");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order")).isOne();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isOne();
    }

    @Test
    void rejectsMalformedJsonBeforeCreatingAnOrder() {
        //given
        var malformed = "{broken";

        //when
        var response = api.post("orders", malformed);

        //then
        error(response, 400, "INVALID_REQUEST", 1001);
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order")).isZero();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }

    @Test
    void refusesToChangeAnExistingOrderWithTheSameExternalId() {
        //given
        json(api.post("orders", ORDER), 202);

        //when
        var response = api.post("orders", ORDER.replace("black", "blue"));

        //then
        error(response, 409, "ORDER_CONFLICT", 1402);
        wiremock.verifyNoCalls();
        assertThat(db.value("SELECT color FROM print_order")).isEqualTo("black");
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isOne();
    }
}
