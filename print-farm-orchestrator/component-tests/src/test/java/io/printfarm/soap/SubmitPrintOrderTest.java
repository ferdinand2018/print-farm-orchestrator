package io.printfarm.soap;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static io.printfarm.generator.FarmDataGenerator.ORDER;
import static io.printfarm.generator.FarmDataGenerator.SOAP_ORDER;
import static io.printfarm.utils.TestMatcher.json;
import static io.printfarm.utils.TestMatcher.soap;
import static io.printfarm.utils.TestMatcher.soapValue;
import static org.assertj.core.api.Assertions.assertThat;

class SubmitPrintOrderTest extends FarmComponentTest {

    @Test
    void createsOneOrderWhenSoapAndRestSubmitTheSamePurchase() throws Exception {
        //given
        var purchase = SOAP_ORDER;

        //when
        var response = api.soap(purchase);
        var duplicate = api.post("orders", ORDER);

        //then
        var id = UUID.fromString(soapValue(soap(response, 200), "id"));
        assertThat(json(duplicate, 202).path("id").asText()).isEqualTo(id.toString());
        kafka.expectOrderEvent(ordersTopic(), id, "ORDER_CREATED");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order")).isOne();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isOne();
    }

    @Test
    void returnsASoapClientFaultWhenTheQuantityIsZero() throws Exception {
        //given
        var invalid = SOAP_ORDER.replace(">12<", ">0<");

        //when
        var response = api.soap(invalid);

        //then
        var fault = soap(response, 500);
        assertThat(fault.getElementsByTagNameNS("*", "faultcode").item(0).getTextContent()).endsWith("Client");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM print_order")).isZero();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }
}
