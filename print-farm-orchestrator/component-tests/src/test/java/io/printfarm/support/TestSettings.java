package io.printfarm.support;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Test overrides are scoped to a single application process and never written to a config file. */
final class TestSettings {

    private final TestRun run;
    private final ComponentStack stack;
    private final Map<String, String> values = new HashMap<>();

    TestSettings(TestRun run) {
        this.run = run;
        this.stack = run.stack;
    }

    Map<String, String> build(Map<String, String> overrides) {
        application();
        databases();
        messaging();
        partners();
        values.putAll(overrides);
        credentials(stack.secrets());
        return Map.copyOf(values);
    }

    private void application() {
        values.put("spring.profiles.active", "component");
        values.put("server.address", "127.0.0.1");
        values.put("server.port", "0");
        values.put("server.shutdown", "immediate");
        values.put("app.security.enabled", "false");
        values.put("app.demo.enabled", "false");
        values.put("app.cache.shared", "true");
        values.put("app.flags.remote", "false");
        values.put("management.otlp.tracing.export.enabled", "false");
        values.put("management.tracing.sampling.probability", "1.0");
        values.put("springdoc.api-docs.enabled", "false");
        values.put("springdoc.swagger-ui.enabled", "false");
        values.put("spring.lifecycle.timeout-per-shutdown-phase", "2s");
    }

    private void databases() {
        values.put("spring.datasource.url", stack.database().url());
        values.put("spring.datasource.hikari.connection-init-sql", "SET search_path TO " + run.namespace + ",public");
        values.put("spring.flyway.default-schema", run.namespace);
        values.put("spring.jpa.properties.hibernate.default_schema", run.namespace);
        values.put("spring.cassandra.contact-points", stack.contactPoints());
        values.put("spring.cassandra.local-datacenter", ComponentStack.DC);
        values.put("spring.cassandra.keyspace-name", run.namespace);
        values.put("valkey.host", stack.cacheHost());
        values.put("valkey.port", Integer.toString(stack.cachePort()));
    }

    private void messaging() {
        values.put("spring.kafka.bootstrap-servers", stack.kafka());
        values.put("spring.kafka.consumer.group-id", run.topics.group());
        values.put("app.telemetry.enabled", "true");
        values.put("app.telemetry.topic", run.topics.readings());
        values.put("app.telemetry.events-topic", run.topics.events());
        values.put("app.telemetry.group-id", run.topics.group());
        values.put("app.events.enabled", "true");
        values.put("app.events.topic", run.topics.orders());
        values.put("app.events.delay-ms", "200");
        values.put("app.outbox.initial-delay", "1h");
        values.put("app.outbox.poll-ms", "200");
    }

    private void partners() {
        values.put("app.partners.enabled", "true");
        for (String system : List.of("printer", "catalog", "warehouse")) {
            String prefix = "client." + system + ".";
            values.put(prefix + "retry.delay", "15ms");
            values.put(prefix + "retry.max-attempt", "3");
            values.put(prefix + "host", stack.partners().baseUrl() + ("warehouse".equals(system) ? "/ws" : ""));
        }
        values.put("client.catalog.circuit-breaker.open-duration", "4s");
    }

    private void credentials(Map<String, String> secrets) {
        values.put("spring.datasource.username", secrets.get("db_login"));
        values.put("spring.datasource.password", secrets.get("db_password"));
        values.put("spring.cassandra.username", secrets.get("cassandra_login"));
        values.put("spring.cassandra.password", secrets.get("cassandra_password"));
        values.put("valkey.username", secrets.get("valkey_login"));
        values.put("valkey.password", secrets.get("valkey_password"));
        values.put("client.printer.api-key", secrets.get("octoprint_api_key"));
        values.put("client.catalog.login", secrets.get("catalog_login"));
        values.put("client.catalog.password", secrets.get("catalog_password"));
        values.put("client.warehouse.login", secrets.get("warehouse_login"));
        values.put("client.warehouse.password", secrets.get("warehouse_password"));
    }
}
