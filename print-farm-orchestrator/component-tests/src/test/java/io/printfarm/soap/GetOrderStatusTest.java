package io.printfarm.soap;

import io.printfarm.FarmComponentTest;
import org.junit.jupiter.api.Test;

import static io.printfarm.utils.TestMatcher.soap;
import static io.printfarm.utils.TestMatcher.soapValue;
import static org.assertj.core.api.Assertions.assertThat;

class GetOrderStatusTest extends FarmComponentTest {

    @Test
    void returnsTheCurrentOrderState() throws Exception {
        //given
        var id = db.order(12);
        var request = "<p:GetOrderStatusRequest><p:id>" + id + "</p:id></p:GetOrderStatusRequest>";

        //when
        var response = api.soap(request);

        //then
        var envelope = soap(response, 200);
        assertThat(soapValue(envelope, "id")).isEqualTo(id.toString());
        assertThat(soapValue(envelope, "state")).isEqualTo("QUEUED");
        assertThat(soapValue(envelope, "remaining")).isEqualTo("12");
        wiremock.verifyNoCalls();
        assertThat(db.count("SELECT count(*) FROM outbox_event")).isZero();
    }
}
