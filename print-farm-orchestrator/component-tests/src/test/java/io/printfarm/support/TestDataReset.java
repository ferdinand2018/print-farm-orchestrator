package io.printfarm.support;

import com.datastax.oss.driver.api.core.CqlSession;
import io.printfarm.utils.FarmDatabase;

import java.sql.SQLException;
import java.time.Duration;

import static org.awaitility.Awaitility.await;

final class TestDataReset {

    private static final String ACTIVE_DELIVERIES = """
            SELECT count(*) FROM outbox_event
            WHERE owner IS NOT NULL
               OR (delivery_state = 'PENDING' AND (destination = 'kafka' OR next_attempt_at <= now()))
            """;

    private static final String TRUNCATE_FARM = """
            TRUNCATE print_attempt, print_order, print_profile, printer, booking, spool,
                     outbox_event, plan_snapshot, schedule RESTART IDENTITY
            """;

    private TestDataReset() {
    }

    // Inbound offsets must be committed first because a listener can enqueue order events.
    static void awaitIdle(ComponentStack stack,
                          String namespace) throws SQLException {
        try (var db = new FarmDatabase(stack.database().open(namespace))) {
            await("Outbox deliveries for " + namespace)
                    .pollDelay(Duration.ZERO)
                    .pollInterval(Duration.ofMillis(50))
                    .atMost(Duration.ofSeconds(45))
                    .until(() -> db.count(ACTIVE_DELIVERIES) == 0);
        }
    }

    static void clear(ComponentStack stack,
                      String namespace) throws SQLException {
        resetFarm(stack.database(), namespace);
        clearTelemetry(stack.cassandra(), namespace + ".printer_history");
        clearTelemetry(stack.cassandra(), namespace + ".printer_event_identity");
    }

    private static void resetFarm(TestDatabase database,
                                  String namespace) throws SQLException {
        try (var db = database.open(namespace); var sql = db.createStatement()) {
            db.setAutoCommit(false);
            sql.execute("SET LOCAL lock_timeout = '5s'");
            sql.execute(TRUNCATE_FARM);
            // One negative scenario deletes the row installed by V1.
            sql.executeUpdate("INSERT INTO schedule (id, revision) VALUES (1, 0)");
            db.commit();
        }
    }

    private static void clearTelemetry(CqlSession session,
                                       String table) {
        // Most scenarios never write telemetry. Avoid unnecessary Cassandra snapshots.
        if (session.execute("SELECT printer_id FROM " + table + " LIMIT 1").one() != null) {
            session.execute("TRUNCATE " + table);
        }
    }
}
