package io.printfarm.utils;

import com.github.tomakehurst.wiremock.WireMockServer;

import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.equalToJson;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

public final class WiremockUtils {

    private static final String JOB = "/printers/P1/api/job";
    private static final String START = "/printers/P1/api/files/local/bracket-12.gcode";
    private static final String MATERIALS = "/materials";
    private static final String WAREHOUSE = "/ws";
    private static final String SELECT_FILE = """
            {"command":"select","print":true}
            """;

    private final WireMockServer server;
    private final String printerKey;

    public WiremockUtils(WireMockServer server,
                         String printerKey) {
        this.server = server;
        this.printerKey = printerKey;
    }

    public void printerState(String state) {
        server.stubFor(get(JOB).withHeader("X-Api-Key", equalTo(printerKey)).willReturn(okJson("""
                {"state":"%s","job":{"file":{"name":"bracket-12.gcode"}}}
                """.formatted(state))));
    }

    public void material(int status) {
        var response = status == 200 ? okJson("""
                {"code":"PLA","enabled":true}
                """) : aResponse().withStatus(status);
        server.stubFor(get(urlPathEqualTo(MATERIALS)).withQueryParam("code", equalTo("PLA"))
                .withHeader("Authorization", matching("Basic .+")).willReturn(response));
    }

    public void launch(UUID id,
                       int status) {
        printerState("Operational");
        material(200);
        server.stubFor(post(START).withHeader("X-Api-Key", equalTo(printerKey))
                .withHeader("X-Attempt-Id", equalTo(id.toString())).withRequestBody(equalToJson(SELECT_FILE))
                .willReturn(aResponse().withStatus(status)));
    }

    public void warehouse(UUID id,
                          String operation,
                          String fields) {
        var body = """
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/">
                    <s:Body>
                        <ReservationResponse xmlns="urn:printfarm:warehouse:v1">
                            <attemptId>%s</attemptId>%s
                        </ReservationResponse>
                    </s:Body>
                </s:Envelope>
                """.formatted(id, fields);
        server.stubFor(post(WAREHOUSE).withHeader("Authorization", matching("Basic .+"))
                .withRequestBody(containing(">" + operation + "<"))
                .withRequestBody(containing(id.toString())).willReturn(aResponse().withBody(body)
                        .withHeader("Content-Type", "text/xml; charset=UTF-8")));
    }

    public void warehouseFailure(int status) {
        server.stubFor(post(WAREHOUSE).willReturn(aResponse().withStatus(status)));
    }

    public void verifyWarehouse(UUID id,
                                String operation,
                                int calls) {
        server.verify(calls, postRequestedFor(urlEqualTo(WAREHOUSE))
                .withRequestBody(containing(">" + operation + "<"))
                .withRequestBody(containing(id.toString())));
    }

    public void verifyLookup(int printerCalls,
                             int catalogCalls) {
        server.verify(printerCalls, getRequestedFor(urlEqualTo(JOB)).withHeader("X-Api-Key", equalTo(printerKey)));
        server.verify(catalogCalls, getRequestedFor(urlPathEqualTo(MATERIALS)).withQueryParam("code", equalTo("PLA")));
    }

    public void verifyLaunch(UUID id) {
        server.verify(1, postRequestedFor(urlEqualTo(START))
                .withHeader("X-Api-Key", equalTo(printerKey)).withHeader("X-Attempt-Id", equalTo(id.toString()))
                .withRequestBody(equalToJson(SELECT_FILE)));
    }

    public void verifyNoLaunch() {
        server.verify(0, postRequestedFor(urlEqualTo(START)));
    }

    public void verifyNoCalls() {
        assertThat(server.getAllServeEvents()).isEmpty();
    }

    public void verifyNoTraceData() {
        for (var event : server.getAllServeEvents()) {
            var request = event.getRequest();
            TestMatcher.noTrace(request.getHeaders().keys(), request.getBodyAsString());
        }
        assertThat(server.findAllUnmatchedRequests()).as("Unexpected partner requests").isEmpty();
    }
}
