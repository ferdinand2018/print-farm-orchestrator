package io.printfarm.utils;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

public final class FarmDatabase implements AutoCloseable {

    private final Connection connection;

    public FarmDatabase(Connection connection) {
        this.connection = connection;
    }

    public UUID order(int quantity) {
        var id = UUID.randomUUID();
        execute("""
                INSERT INTO print_order (id, source, external_id, model, material, color, quantity, due_at,
                                         urgent, created_at, cancelled)
                VALUES (?, 'shop', ?, 'bracket-v1', 'PLA', 'black', ?, now() + interval '1 day', false, now(), false)
                """, id, id.toString(), quantity);
        return id;
    }

    public UUID attempt(String state) {
        var id = UUID.randomUUID();
        execute("""
                INSERT INTO print_attempt (id, order_id, printer_id, profile_id, spool_id, file_name,
                                           pieces, grams, start_at, end_at, state, last_sequence)
                VALUES (?, ?, 'P1', 'B12', 'S1', 'bracket-12.gcode', 12, 200, now(),
                        now() + interval '100 minutes', ?, -1)
                """, id, order(12), state);
        return id;
    }

    public void verifyTransitions(UUID attemptId,
                                  String first,
                                  String second) {
        var events = value("""
                SELECT string_agg(event_type, ',' ORDER BY seq) FROM outbox_event
                WHERE destination = 'kafka' AND aggregate_id = (SELECT order_id FROM print_attempt WHERE id = ?)
                """, attemptId);
        assertThat(events).isEqualTo(first + "," + second);
        assertThat(count("SELECT count(*) FROM outbox_event WHERE destination <> 'kafka'")).isZero();
    }

    public String attemptState(UUID id) {
        return value("SELECT state FROM print_attempt WHERE id = ?", id);
    }

    public int count(String query,
                     Object... params) {
        return Integer.parseInt(value(query, params));
    }

    public String value(String query,
                        Object... params) {
        try (var statement = connection.prepareStatement(query)) {
            bind(statement, params);
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).as("Missing row for %s", query).isTrue();
                var result = rows.getString(1);
                assertThat(rows.next()).as("Extra row for %s", query).isFalse();
                return result;
            }
        } catch (SQLException exception) {
            throw new AssertionError(query, exception);
        }
    }

    public void execute(String query,
                        Object... params) {
        try (var statement = connection.prepareStatement(query)) {
            bind(statement, params);
            assertThat(statement.executeUpdate()).as("Affected rows for %s", query).isEqualTo(1);
        } catch (SQLException exception) {
            throw new AssertionError(query, exception);
        }
    }

    public JsonNode snapshot() throws IOException, SQLException {
        try (var statement = connection.prepareStatement("SELECT compressed_input FROM plan_snapshot");
             var rows = statement.executeQuery()) {
            assertThat(rows.next()).isTrue();
            try (var gzip = new GZIPInputStream(new ByteArrayInputStream(rows.getBytes(1)))) {
                return JsonUtils.parseJson(gzip.readAllBytes(), JsonNode.class);
            }
        }
    }

    private void bind(PreparedStatement statement,
                      Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            statement.setObject(i + 1, params[i]);
        }
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
