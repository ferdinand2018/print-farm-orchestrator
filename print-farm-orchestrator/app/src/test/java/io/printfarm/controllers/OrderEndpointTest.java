package io.printfarm.controllers;

import io.printfarm.config.OrderSoapConfig;
import io.printfarm.model.OrderCommand;
import io.printfarm.model.OrderStatus;
import io.printfarm.service.OrderGatewayService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.ws.config.annotation.EnableWs;
import org.springframework.ws.test.server.MockWebServiceClient;
import org.springframework.ws.wsdl.wsdl11.Wsdl11Definition;
import org.springframework.xml.transform.StringResult;
import org.springframework.xml.transform.StringSource;

import java.time.Instant;
import java.util.NoSuchElementException;
import java.util.UUID;
import javax.xml.transform.TransformerFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.ws.test.server.RequestCreators.withPayload;
import static org.springframework.ws.test.server.ResponseMatchers.clientOrSenderFault;
import static org.springframework.ws.test.server.ResponseMatchers.payload;
import static org.springframework.ws.test.server.ResponseMatchers.serverOrReceiverFault;

@SpringJUnitConfig(OrderEndpointTest.Config.class)
class OrderEndpointTest {

    private static final UUID ORDER_ID = UUID.fromString("35790cd1-d518-48e7-8967-a2749102e981");
    private static final String SUBMIT = """
            <SubmitPrintOrderRequest xmlns="urn:printfarm:orders:v1">
                <source>shop</source><externalId>A-48</externalId><model>bracket-v1</model>
                <material>PLA</material><color>black</color><quantity>48</quantity>
                <dueAt>2031-07-01T16:00:00+03:00</dueAt>
            </SubmitPrintOrderRequest>""";
    private static final String STATUS = """
            <GetOrderStatusRequest xmlns="urn:printfarm:orders:v1"><id>%s</id></GetOrderStatusRequest>
            """.formatted(ORDER_ID);

    @Configuration(proxyBeanMethods = false)
    @EnableWs
    @Import({OrderSoapConfig.class, OrderEndpoint.class})
    static class Config {
    }

    @MockitoBean
    private OrderGatewayService gateway;

    @Autowired
    private ApplicationContext context;

    @Test
    void wsdlExposesBothOrderOperations() throws Exception {
        var wsdl = context.getBean("orders", Wsdl11Definition.class).getSource();
        var result = new StringResult();
        TransformerFactory.newInstance().newTransformer().transform(wsdl, result);
        assertThat(result.toString()).contains("name=\"SubmitPrintOrder\"", "name=\"GetOrderStatus\"");
    }

    @Test
    void sharesDomainGatewayAndConvertsDatesToUtc() {
        var client = MockWebServiceClient.createClient(context);
        var dueAt = Instant.parse("2031-07-01T13:00:00Z");
        var command = new OrderCommand("shop", "A-48", "bracket-v1", "PLA", "black", 48, dueAt, false);
        when(gateway.submit(command)).thenReturn(ORDER_ID);
        when(gateway.get(ORDER_ID)).thenReturn(new OrderStatus(ORDER_ID, "QUEUED", 0, 48, null));

        client.sendRequest(withPayload(new StringSource(SUBMIT)))
                .andExpect(payload(new StringSource("""
                        <SubmitPrintOrderResponse xmlns="urn:printfarm:orders:v1">
                            <id>%s</id>
                        </SubmitPrintOrderResponse>""".formatted(ORDER_ID))));
        client.sendRequest(withPayload(new StringSource(STATUS)))
                .andExpect(payload(new StringSource("""
                        <GetOrderStatusResponse xmlns="urn:printfarm:orders:v1">
                            <id>%s</id><state>QUEUED</state><accepted>0</accepted><remaining>48</remaining>
                        </GetOrderStatusResponse>""".formatted(ORDER_ID))));
    }

    @Test
    void invalidOrderRejectedBeforeBusinessLogic() {
        var invalid = SUBMIT.replace(">48<", ">0<");
        MockWebServiceClient.createClient(context).sendRequest(withPayload(new StringSource(invalid)))
                .andExpect(clientOrSenderFault());
        verifyNoInteractions(gateway);
    }

    @Test
    void unknownOrderAndInternalFailureHaveDifferentSoapFaultCodes() {
        when(gateway.get(ORDER_ID)).thenThrow(new NoSuchElementException()).thenThrow(new RuntimeException("private"));
        var client = MockWebServiceClient.createClient(context);
        client.sendRequest(withPayload(new StringSource(STATUS))).andExpect(clientOrSenderFault());
        client.sendRequest(withPayload(new StringSource(STATUS))).andExpect(serverOrReceiverFault());
    }
}
