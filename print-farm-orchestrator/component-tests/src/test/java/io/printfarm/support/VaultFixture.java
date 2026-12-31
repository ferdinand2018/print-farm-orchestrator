package io.printfarm.support;

import com.fasterxml.jackson.databind.JsonNode;
import io.printfarm.utils.JsonUtils;
import io.printfarm.utils.RequestValues;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A disposable test Vault emulates the version pin used by External Secrets Operator. */
final class VaultFixture {

    private static final String PATH = "/print-farm-orchestrator/test";
    private static final String DATA = "/v1/secret/data" + PATH;
    private static final String METADATA = "/v1/secret/metadata" + PATH;

    private final String url;
    private final String token;
    private boolean ownsPath;

    VaultFixture(String url,
                 String token) {
        this.url = url;
        this.token = token;
    }

    Map<String, String> provision(Map<String, String> firstVersion) {
        try (var client = client()) {
            // Never overwrite or remove an external secret that this test did not create.
            write(client, firstVersion, 0);
            ownsPath = true;
            var secondVersion = new HashMap<>(firstVersion);
            secondVersion.put("octoprint_api_key", "inactive-version");
            write(client, secondVersion, 1);
            var source = read(client, "?version=1");
            assertThat(source.path("metadata").path("version").asInt()).isOne();
            assertThat(read(client, "").path("metadata").path("version").asInt()).isEqualTo(2);
            return values(source.path("data"), firstVersion);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to initialize component Vault", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Vault setup interrupted", e);
        }
    }

    void clear() throws IOException, InterruptedException {
        if (!ownsPath) {
            return;
        }
        try (var client = client()) {
            var request = request(METADATA).DELETE().build();
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            assertThat(response.statusCode()).as("Remove both test secret versions").isEqualTo(204);
            ownsPath = false;
        }
    }

    private Map<String, String> values(JsonNode data,
                                       Map<String, String> firstVersion) {
        var settings = new HashMap<String, String>();
        for (String key : firstVersion.keySet()) {
            String value = RequestValues.stringValue(data, key, null);
            if (value == null) {
                throw new IllegalStateException("Missing Vault key " + key);
            }
            settings.put(key, value);
        }
        return settings;
    }

    private void write(HttpClient client,
                       Map<String, String> values,
                       int current) throws IOException, InterruptedException {
        var payload = Map.of("data", values, "options", Map.of("cas", current));
        var request = request(DATA).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JsonUtils.serialiseToJson(payload))).build();
        var reply = client.send(request, HttpResponse.BodyHandlers.discarding());
        assertThat(reply.statusCode()).as("Vault KV v2 write, use a fresh test instance").isEqualTo(200);
    }

    private JsonNode read(HttpClient client,
                          String query) throws IOException, InterruptedException {
        var reply = client.send(request(DATA + query).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertThat(reply.statusCode()).as("Vault KV v2 read").isEqualTo(200);
        return JsonUtils.parseJsonTree(reply.body()).path("data");
    }

    private HttpClient client() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create(url + path))
                .timeout(Duration.ofSeconds(5)).header("X-Vault-Token", token);
    }
}
