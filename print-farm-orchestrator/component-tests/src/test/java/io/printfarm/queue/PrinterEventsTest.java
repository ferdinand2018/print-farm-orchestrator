package io.printfarm.queue;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.printfarm.generator.FarmDataGenerator.completed;
import static org.assertj.core.api.Assertions.assertThat;

class PrinterEventsTest extends FarmComponentTest {

    @Test
    void appliesCompletionAndPublishesTheResultToTheOrderTopic() throws Exception {
        //given
        seedFarm();
        var id = db.attempt("PRINTING");
        var orderId = UUID.fromString(db.value("SELECT order_id FROM print_attempt WHERE id = ?", id));
        var completion = completed(id);

        //when
        kafka.publish(eventsTopic(), "P1", completion);

        //then
        var event = kafka.expectOrderEvent(ordersTopic(), orderId, "COMPLETED");
        assertThat(event.path("details").asText()).isEqualTo(id.toString());
        wiremock.verifyNoCalls();
        assertThat(db.attemptState(id)).isEqualTo("UNLOADING");
        assertThat(db.count("SELECT progress FROM print_attempt WHERE id = ?", id)).isEqualTo(100);
        assertThat(historySize()).isOne();
    }
}
