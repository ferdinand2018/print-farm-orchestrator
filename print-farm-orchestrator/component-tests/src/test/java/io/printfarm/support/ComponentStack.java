package io.printfarm.support;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.config.DefaultDriverOption;
import com.datastax.oss.driver.api.core.config.DriverConfigLoader;
import com.github.tomakehurst.wiremock.WireMockServer;
import io.valkey.Jedis;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;

import java.net.InetSocketAddress;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static io.printfarm.constants.FarmConstants.VALKEY_PLAN_LIMIT;
import static org.junit.jupiter.api.Assertions.assertAll;

/** Shared infrastructure for the default process and all isolated processes. */
final class ComponentStack implements ExtensionContext.Store.CloseableResource {

    private static final String LOOPBACK = "(localhost|127\\.0\\.0\\.1)";
    private static final String LOCAL_ENDPOINT = LOOPBACK + ":[0-9]+";
    static final String DC = "datacenter1";

    private List<GenericContainer<?>> services = List.of();
    private TestDatabase database;
    private String kafka;
    private Admin admin;
    private String contactPoints;
    private CqlSession cassandra;
    private String cacheHost;
    private int cachePort;
    private String cachePassword;
    private VaultFixture vault;
    private Map<String, String> credentials;
    private final WireMockServer partners = new WireMockServer(wireMockConfig().bindAddress("127.0.0.1").dynamicPort());

    static ComponentStack start() {
        var stack = new ComponentStack();
        try {
            if (Boolean.parseBoolean(System.getenv("TEST_EXTERNAL_STACK"))) {
                stack.attachLocalProcesses();
            } else {
                stack.startContainers();
            }
            stack.connect();
            stack.partners.start();
            stack.credentials = stack.provisionSecrets();
            return stack;
        } catch (RuntimeException | Error failure) {
            try {
                stack.close();
            } catch (Throwable cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private void startContainers() {
        var postgres = new PostgreSQLContainer<>("postgres:16-alpine")
                .withDatabaseName("farm_component")
                .withUsername("farm_test")
                .withPassword(randomSecret());
        var broker = new KafkaContainer("apache/kafka:4.2.2")
                .withEnv("KAFKA_HEAP_OPTS", "-Xms256m -Xmx512m");
        var history = cassandraContainer();
        cachePassword = randomSecret();
        var cache = new GenericContainer<>("valkey/valkey:8-alpine")
                .withExposedPorts(6379)
                .withCommand("valkey-server", "--requirepass", cachePassword);
        String token = randomSecret();
        var secrets = vaultContainer(token);

        services = List.of(postgres, broker, history, cache, secrets);
        Startables.deepStart(services.stream()).join();
        database = new TestDatabase(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        kafka = broker.getBootstrapServers();
        contactPoints = history.getHost() + ":" + history.getMappedPort(9042);
        cacheHost = cache.getHost();
        cachePort = cache.getMappedPort(6379);
        vault = new VaultFixture("http://" + secrets.getHost() + ":" + secrets.getMappedPort(8200), token);
    }

    private GenericContainer<?> cassandraContainer() {
        return new GenericContainer<>("cassandra:5.0")
                .withEnv("CASSANDRA_DC", DC)
                .withEnv("CASSANDRA_ENDPOINT_SNITCH", "GossipingPropertyFileSnitch")
                .withEnv("MAX_HEAP_SIZE", "1G")
                .withExposedPorts(9042)
                .waitingFor(Wait.forLogMessage(".*Startup complete.*\\n", 1))
                .withStartupTimeout(Duration.ofMinutes(4));
    }

    private GenericContainer<?> vaultContainer(String token) {
        return new GenericContainer<>("hashicorp/vault:1.19.5")
                .withEnv("SKIP_SETCAP", "true")
                .withEnv("VAULT_DEV_ROOT_TOKEN_ID", token)
                .withEnv("VAULT_DEV_LISTEN_ADDRESS", "0.0.0.0:8200")
                .withExposedPorts(8200)
                .withCommand("server", "-dev")
                .waitingFor(Wait.forHttp("/v1/sys/health").forStatusCode(200));
    }

    private void attachLocalProcesses() {
        var url = local("TEST_DB_URL", "jdbc:postgresql://" + LOOPBACK + "(:[0-9]+)?/[a-zA-Z0-9_]+");
        // Exercise parameterized JDBC URLs in local runs too, just like PostgreSQLContainer.
        database = new TestDatabase(url + "?ApplicationName=print-farm-component",
                environment("TEST_DB_USER"), environment("TEST_DB_PASSWORD"));
        kafka = local("TEST_KAFKA_BOOTSTRAP_SERVERS", LOCAL_ENDPOINT);
        contactPoints = local("TEST_CASSANDRA_CONTACT_POINTS", LOCAL_ENDPOINT);
        cacheHost = local("TEST_VALKEY_HOST", LOOPBACK);
        cachePort = Integer.parseInt(environment("TEST_VALKEY_PORT"));
        cachePassword = environment("TEST_VALKEY_PASSWORD");
        vault = new VaultFixture(local("TEST_VAULT_ADDR", "http://" + LOCAL_ENDPOINT),
                environment("TEST_VAULT_TOKEN"));
    }

    private void connect() {
        var address = URI.create("cql://" + contactPoints);
        // Dropping a populated keyspace may flush SSTables before the schema change returns.
        var config = DriverConfigLoader.programmaticBuilder()
                .withDuration(DefaultDriverOption.REQUEST_TIMEOUT, Duration.ofSeconds(30))
                .build();
        cassandra = CqlSession.builder()
                .withConfigLoader(config)
                .withLocalDatacenter(DC)
                .addContactPoint(new InetSocketAddress(address.getHost(), address.getPort()))
                .build();
        admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, kafka));
        try (var client = cache()) {
            if (client.dbSize() != 0) {
                throw new IllegalStateException("Component tests require an empty disposable Valkey database");
            }
        }
    }

    private Jedis cache() {
        var client = new Jedis(cacheHost, cachePort);
        client.auth("default", cachePassword);
        return client;
    }

    void resetCache() {
        try (var client = cache()) {
            client.del(VALKEY_PLAN_LIMIT);
            if (client.dbSize() != 0) {
                throw new IllegalStateException("Unexpected Valkey data after cleanup");
            }
        }
    }

    private Map<String, String> provisionSecrets() {
        return vault.provision(Map.ofEntries(
                Map.entry("db_login", database.username()), Map.entry("db_password", database.password()),
                Map.entry("valkey_login", "default"), Map.entry("valkey_password", cachePassword),
                Map.entry("cassandra_login", ""), Map.entry("cassandra_password", ""),
                Map.entry("kafka_login", ""), Map.entry("kafka_password", ""),
                Map.entry("catalog_login", "test-catalog"), Map.entry("catalog_password", randomSecret()),
                Map.entry("warehouse_login", "test-stock"), Map.entry("warehouse_password", randomSecret()),
                Map.entry("octoprint_api_key", randomSecret())));
    }

    Map<String, String> secrets() {
        return credentials;
    }

    WireMockServer partners() {
        return partners;
    }

    TestDatabase database() {
        return database;
    }

    String kafka() {
        return kafka;
    }

    Admin admin() {
        return admin;
    }

    CqlSession cassandra() {
        return cassandra;
    }

    String contactPoints() {
        return contactPoints;
    }

    String cacheHost() {
        return cacheHost;
    }

    int cachePort() {
        return cachePort;
    }

    @Override
    public void close() {
        assertAll("Shared infrastructure cleanup",
                partners::stop,
                () -> {
                    if (vault != null) {
                        vault.clear();
                    }
                },
                () -> {
                    if (admin != null) {
                        admin.close(Duration.ofSeconds(5));
                    }
                },
                () -> {
                    if (cassandra != null) {
                        cassandra.close();
                    }
                },
                () -> services.reversed().forEach(GenericContainer::stop));
    }

    private static String randomSecret() {
        return UUID.randomUUID().toString();
    }

    private static String environment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing test setting " + name);
        }
        return value;
    }

    private static String local(String name,
                                String pattern) {
        String value = environment(name);
        if (!value.matches(pattern)) {
            throw new IllegalArgumentException(name + " must point to a local disposable service");
        }
        return value;
    }
}
