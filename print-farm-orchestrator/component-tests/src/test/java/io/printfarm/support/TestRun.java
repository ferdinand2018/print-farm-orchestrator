package io.printfarm.support;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertAll;

final class TestRun implements AutoCloseable {

    final ComponentStack stack;
    final String namespace = "test_" + UUID.randomUUID().toString().replace("-", "");
    final TestTopics topics = new TestTopics(namespace);
    final TestApplication application = new TestApplication(namespace);
    private boolean topicsCreated;

    TestRun(ComponentStack stack) {
        this.stack = stack;
    }

    void start(Map<String, String> overrides) throws Exception {
        stack.cassandra().execute("CREATE KEYSPACE " + namespace +
                " WITH replication = {'class':'NetworkTopologyStrategy','datacenter1':'1'}");
        topics.create(stack.admin());
        topicsCreated = true;
        topics.awaitEmpty(stack.admin());
        var settings = new TestSettings(this).build(overrides);
        application.start(settings);
    }

    void resetData() throws Exception {
        topics.awaitConsumption(stack.admin());
        TestDataReset.awaitIdle(stack, namespace);
        topics.clear(stack.admin());
        TestDataReset.clear(stack, namespace);
    }

    void seedFarm() {
        try (var db = stack.database().open(namespace)) {
            ScriptUtils.executeSqlScript(db, new ClassPathResource("db/demo/V1000__demo.sql"));
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not seed the printer farm", failure);
        }
    }

    @Override
    public void close() throws Exception {
        application.close();
        assertAll("Component data cleanup",
                () -> stack.database().drop(namespace),
                () -> stack.cassandra().execute("DROP KEYSPACE IF EXISTS " + namespace),
                this::removeTopics);
    }

    private void removeTopics() throws Exception {
        if (topicsCreated) {
            topics.remove(stack.admin());
        }
    }
}
