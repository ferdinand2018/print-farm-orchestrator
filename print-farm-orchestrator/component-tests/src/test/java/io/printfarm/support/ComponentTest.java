package io.printfarm.support;

import com.datastax.oss.driver.api.core.CqlSession;
import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.extension.ExtendWith;

import java.net.URI;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Map;

/** Tests share a clean application unless the method or class requests a private process. */
@ExtendWith(StackResolver.class)
public abstract class ComponentTest {

    private TestRun run;

    @BeforeEach
    final void prepare(ComponentSuite suite,
                       TestInfo test) throws Exception {
        boolean isolated = test.getTestMethod().orElseThrow().isAnnotationPresent(IsolatedApplication.class)
                || getClass().isAnnotationPresent(IsolatedApplication.class);
        run = suite.begin(isolated, properties());
        System.out.printf("%s uses %s application log %s%n", test.getDisplayName(),
                isolated ? "isolated" : "shared", applicationLog().getFileName());
    }

    protected Map<String, String> properties() {
        return Map.of();
    }

    protected final void seedFarm() {
        run.seedFarm();
    }

    protected final URI baseUri() {
        return run.application.baseUri();
    }

    protected final Path applicationLog() {
        return run.application.log();
    }

    protected final WireMockServer partners() {
        return run.stack.partners();
    }

    protected final String printerKey() {
        return run.stack.secrets().get("octoprint_api_key");
    }

    protected final String bootstrapServers() {
        return run.stack.kafka();
    }

    protected final String ordersTopic() {
        return run.topics.orders();
    }

    protected final String readingsTopic() {
        return run.topics.readings();
    }

    protected final String eventsTopic() {
        return run.topics.events();
    }

    /** Close the returned connection in the test or fixture that opened it. */
    protected final Connection postgres() {
        return run.stack.database().open(run.namespace);
    }

    /** The suite owns this session. Always qualify tables with keyspace(). */
    protected final CqlSession cassandra() {
        return run.stack.cassandra();
    }

    protected final String keyspace() {
        return run.namespace;
    }
}
