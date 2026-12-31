package io.printfarm.utils;

import com.fasterxml.jackson.databind.JsonNode;
import org.w3c.dom.Document;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

public final class TestMatcher {

    private static final Set<String> TRACE_HEADERS = Set.of(
            "traceparent", "tracestate", "baggage", "traceid", "spanid", "x-trace-id", "x-span-id",
            "x-b3-traceid", "x-b3-spanid", "b3");
    private static final Pattern TRACE_FIELDS = Pattern.compile(
            "(?i)(?:\"(?:traceId|spanId|traceparent)\"\\s*:|<(?:[\\w-]+:)?(?:traceId|spanId|traceparent)\\b)");

    private TestMatcher() {
    }

    public static void noTrace(Collection<String> headers,
                               String body) {
        for (String header : headers) {
            assertThat(TRACE_HEADERS).doesNotContain(header.toLowerCase(Locale.ROOT));
        }
        assertThat(TRACE_FIELDS.matcher(body).find()).as("Unexpected trace field in %s", body).isFalse();
    }

    public static void status(HttpResponse<String> response,
                              int expected) {
        assertThat(response.statusCode()).as("%s %s", response.uri(), response.body()).isEqualTo(expected);
        noTrace(response.headers().map().keySet(), response.body());
    }

    public static JsonNode json(HttpResponse<String> response,
                                int expected) {
        status(response, expected);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/json");
        return JsonUtils.parseJsonTree(response.body());
    }

    public static void error(HttpResponse<String> response,
                             int expected,
                             String code,
                             int number) {
        var body = json(response, expected);
        assertThat(body.path("status").asInt()).isEqualTo(expected);
        assertThat(body.path("code").asText()).isEqualTo(code);
        assertThat(body.path("errorCode").asInt()).isEqualTo(number);
        assertThat(body.path("message").asText()).isNotBlank().doesNotContainPattern("\\p{IsCyrillic}");
        assertThat(OffsetDateTime.parse(body.path("timestamp").asText())).isNotNull();
        assertThat(response.body()).doesNotContain("stackTrace", "Exception", "jdbc:", "127.0.0.1");
    }

    public static void assertPartnerLog(Path applicationLog) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            try (var lines = Files.lines(applicationLog)) {
                var failures = lines.filter(line -> line.startsWith("{"))
                        .filter(line -> line.contains("Partner request failed") || line.contains("REST operation failed"))
                        .map(JsonUtils::parseJsonTree)
                        .toList();
                assertCorrelatedFailures(failures);
            }
        });
    }

    private static void assertCorrelatedFailures(List<JsonNode> failures) {
        var partner = failures.stream().filter(line -> line.path("attempts").asInt() == 3).toList();
        assertThat(partner).hasSize(1);
        var entry = partner.getFirst();
        assertThat(entry.path("statusCode").asInt()).isEqualTo(503);
        assertThat(entry.path("operation").asText()).isEqualTo("MATERIAL_LOOKUP");
        assertThat(entry.has("traceId") || entry.has("spanId")).isFalse();
        var traceId = entry.path("mdc").path("traceId").asText();
        assertThat(traceId).matches("[a-f0-9]{32}");
        assertThat(entry.path("mdc").path("spanId").asText()).matches("[a-f0-9]{16}");
        assertThat(failures).anySatisfy(rest -> {
            assertThat(rest.path("message").asText()).isEqualTo("REST operation failed");
            assertThat(rest.path("mdc").path("traceId").asText()).isEqualTo(traceId);
        });
    }

    public static Document soap(HttpResponse<String> response,
                                int expected) throws Exception {
        status(response, expected);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("text/xml");
        return XmlUtils.parseXmlDocument(response.body().getBytes(StandardCharsets.UTF_8));
    }

    public static String soapValue(Document document,
                                   String field) {
        var nodes = document.getElementsByTagNameNS("urn:printfarm:orders:v1", field);
        assertThat(nodes.getLength()).as("SOAP response field %s", field).isEqualTo(1);
        return nodes.item(0).getTextContent();
    }
}
