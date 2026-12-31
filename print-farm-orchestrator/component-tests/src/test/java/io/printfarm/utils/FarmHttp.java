package io.printfarm.utils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class FarmHttp implements AutoCloseable {

    private static final String API = "/api/v1/";
    private static final String JSON = "application/json";
    private static final String XML = "text/xml; charset=UTF-8";

    private final URI baseUri;
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    public FarmHttp(URI baseUri) {
        this.baseUri = baseUri;
    }

    public HttpResponse<String> get(String path) {
        return send(request(API + path).GET().build());
    }

    public HttpResponse<String> openMetrics() {
        return send(request("/actuator/prometheus")
                .header("Accept", "application/openmetrics-text; version=1.0.0")
                .GET().build());
    }

    public HttpResponse<String> post(String path) {
        return send(request(API + path).POST(HttpRequest.BodyPublishers.noBody()).build());
    }

    public HttpResponse<String> post(String path,
                                     Object body) {
        String payload = body instanceof String raw ? raw : JsonUtils.serialiseToJson(body);
        return submit(API + path, JSON, payload);
    }

    public HttpResponse<String> soap(String payload) {
        String envelope = """
                <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" xmlns:p="urn:printfarm:orders:v1">
                    <s:Body>%s</s:Body>
                </s:Envelope>
                """.formatted(payload);
        return submit("/ws", XML, envelope);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(baseUri.resolve(path)).timeout(Duration.ofSeconds(25));
    }

    private HttpResponse<String> submit(String path,
                                        String type,
                                        String payload) {
        var request = request(path).header("Content-Type", type)
                .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        return send(request);
    }

    private HttpResponse<String> send(HttpRequest request) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted calling " + request.uri(), exception);
        } catch (IOException exception) {
            throw new AssertionError("Could not reach " + request.uri(), exception);
        }
    }

    @Override
    public void close() {
        client.close();
    }
}
