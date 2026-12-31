package io.printfarm.config;

import com.datastax.oss.driver.api.core.CqlSession;
import com.datastax.oss.driver.api.core.config.DriverConfigLoader;
import com.datastax.oss.driver.api.core.ssl.ProgrammaticSslEngineFactory;
import org.cognitor.cassandra.migration.Database;
import org.cognitor.cassandra.migration.MigrationConfiguration;
import org.cognitor.cassandra.migration.MigrationRepository;
import org.cognitor.cassandra.migration.MigrationTask;
import org.cognitor.cassandra.migration.collector.FailOnDuplicatesCollector;
import org.cognitor.cassandra.migration.scanner.ScannerRegistry;
import org.springframework.boot.autoconfigure.cassandra.CassandraProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.data.cassandra.core.CassandraTemplate;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import java.net.InetSocketAddress;
import java.net.URI;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.stream.Collectors;
import javax.net.ssl.SSLContext;

import static com.datastax.oss.driver.api.core.config.DefaultDriverOption.REQUEST_CONSISTENCY;
import static com.datastax.oss.driver.api.core.config.DefaultDriverOption.REQUEST_TIMEOUT;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "true")
@EnableConfigurationProperties(CassandraProperties.class)
public class TelemetryCassandraConfig {

    @Bean(destroyMethod = "close")
    CqlSession telemetrySession(CassandraProperties properties) throws NoSuchAlgorithmException {
        MigrationRepository scripts = migrationRepository();
        Assert.state(scripts.getLatestVersion() > 0, "Missing Cassandra migrations");
        var migration = new MigrationConfiguration().withKeyspaceName(properties.getKeyspaceName());

        // The migration library issues USE and closes its session. Never share it with readers.
        try (CqlSession session = connect(properties, Duration.ofSeconds(30))) {
            new MigrationTask(new Database(session, migration), scripts, true).migrate();
        }

        Duration timeout = properties.getRequest().getTimeout();
        return connect(properties, timeout != null ? timeout : Duration.ofSeconds(5));
    }

    @Bean
    CassandraTemplate telemetryTemplate(CqlSession telemetrySession) {
        return new CassandraTemplate(telemetrySession);
    }

    static MigrationRepository migrationRepository() {
        // Spring Boot stores application resources under BOOT-INF/classes in the executable JAR.
        var scanners = new ScannerRegistry();
        var resources = new PathMatchingResourcePatternResolver();
        scanners.register(ScannerRegistry.JAR_SCHEME, (path, uri) ->
                Arrays.stream(resources.getResources("classpath*:" + path + "*.cql"))
                        .map(resource -> path + resource.getFilename())
                        .collect(Collectors.toSet()));
        return new MigrationRepository(MigrationRepository.DEFAULT_SCRIPT_PATH, new FailOnDuplicatesCollector(), scanners);
    }

    private CqlSession connect(CassandraProperties properties, Duration timeout) throws NoSuchAlgorithmException {
        var config = DriverConfigLoader.programmaticBuilder()
                .withDuration(REQUEST_TIMEOUT, timeout)
                .withString(REQUEST_CONSISTENCY, "LOCAL_QUORUM")
                .build();
        var builder = CqlSession.builder()
                .withConfigLoader(config)
                .withKeyspace(properties.getKeyspaceName())
                .withLocalDatacenter(properties.getLocalDatacenter());
        for (String address : properties.getContactPoints()) {
            URI node = URI.create("cql://" + address.trim());
            Assert.hasText(node.getHost(), "Invalid Cassandra contact point");
            int port = node.getPort() == -1 ? properties.getPort() : node.getPort();
            builder.addContactPoint(new InetSocketAddress(node.getHost(), port));
        }
        if (StringUtils.hasText(properties.getUsername())) {
            builder.withAuthCredentials(properties.getUsername(), properties.getPassword());
        }
        if (properties.getSsl().isEnabled()) {
            builder.withSslEngineFactory(new ProgrammaticSslEngineFactory(SSLContext.getDefault(), null, true));
        }
        return builder.build();
    }
}
