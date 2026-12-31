package io.printfarm.support;

import io.printfarm.utils.JsonUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import static org.awaitility.Awaitility.await;

final class TestApplication implements AutoCloseable {

    private static final Pattern STARTED = Pattern.compile("Tomcat started on port (\\d+)");
    private static final Set<String> INHERITED = Set.of("Path", "PATH", "SystemRoot", "WINDIR", "HOME",
            "TEMP", "TMP", "TMPDIR", "LANG", "TZ", "USERPROFILE");

    private final Path log;
    private Process process;
    private Thread shutdown;
    private URI baseUri;

    TestApplication(String namespace) {
        log = Path.of(System.getProperty("component.logs"), namespace + ".log");
    }

    URI baseUri() {
        return baseUri;
    }

    Path log() {
        return log;
    }

    void start(Map<String, String> properties) throws IOException {
        Files.createDirectories(log.getParent());
        var builder = new ProcessBuilder(javaExecutable(), "-XX:TieredStopAtLevel=1", "-XX:ActiveProcessorCount=3",
                "-Xms96m", "-Xmx512m", "-Dfile.encoding=UTF-8",
                // Single-node schema events and migration session shutdown need no multi-second grace period.
                "-Ddatastax-java-driver.advanced.metadata.schema.debouncer.window=50ms",
                "-Ddatastax-java-driver.advanced.metadata.schema-agreement.interval=25ms",
                "-Ddatastax-java-driver.advanced.netty.admin-group.shutdown.quiet-period=0",
                "-Ddatastax-java-driver.advanced.netty.io-group.shutdown.quiet-period=0",
                "-jar", System.getProperty("component.jar"));
        builder.environment().keySet().retainAll(INHERITED);
        builder.environment().put("SPRING_APPLICATION_JSON", JsonUtils.serialiseToJson(properties));
        process = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        shutdown = new Thread(() -> process.destroyForcibly());
        Runtime.getRuntime().addShutdownHook(shutdown);
        awaitReadiness();
    }

    private String javaExecutable() {
        String executable = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", executable).toString();
    }

    private void awaitReadiness() {
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
            await("Packaged application readiness, see " + log).atMost(Duration.ofSeconds(90))
                    .pollInterval(Duration.ofMillis(100))
                    .until(() -> ready(client));
        }
    }

    private boolean ready(HttpClient client) throws IOException, InterruptedException {
        if (!process.isAlive()) {
            throw new IllegalStateException("Application exited with " + process.exitValue() + ". Check " + log);
        }
        if (baseUri == null && !discoverPort()) {
            return false;
        }
        var probe = HttpRequest.newBuilder(baseUri.resolve("/actuator/health/readiness"))
                .timeout(Duration.ofSeconds(3)).GET().build();
        try {
            return client.send(probe, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (IOException notReady) {
            return false;
        }
    }

    private boolean discoverPort() throws IOException {
        var port = STARTED.matcher(Files.readString(log));
        if (!port.find()) {
            return false;
        }
        baseUri = URI.create("http://127.0.0.1:" + port.group(1) + "/");
        return true;
    }

    @Override
    public void close() throws InterruptedException {
        if (process == null) {
            return;
        }
        process.destroy();
        if (!process.waitFor(5, TimeUnit.SECONDS)) {
            process.destroyForcibly().waitFor();
        }
        Runtime.getRuntime().removeShutdownHook(shutdown);
    }
}
