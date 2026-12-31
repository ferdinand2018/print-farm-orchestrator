package io.printfarm.repository;

import com.datastax.oss.driver.api.core.cql.ResultSet;
import com.datastax.oss.driver.api.core.cql.Row;
import io.printfarm.exception.ApplicationException;
import io.printfarm.model.PrinterEvent;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.model.enums.PrinterEventKind;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.cassandra.core.CassandraTemplate;
import org.springframework.data.cassandra.core.cql.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@Repository
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "true")
class CassandraTelemetryRepository implements TelemetryRepository {

    private static final String CLAIM_EVENT = """
            INSERT INTO printer_event_identity (
                source_name, event_id, printer_id, recorded_at, format_version,
                attempt_id, sequence_number, event_kind, progress, nozzle_c, bed_c
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) IF NOT EXISTS
            """;

    private static final String SAVE_HISTORY = """
            INSERT INTO printer_history (
                printer_id, bucket_day, recorded_at, source_name, event_id,
                format_version, attempt_id, sequence_number, event_kind, progress, nozzle_c, bed_c
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private static final String FIND_BY_DAY = """
            SELECT printer_id, recorded_at, source_name, event_id, format_version, attempt_id,
                   sequence_number, event_kind, progress, nozzle_c, bed_c
            FROM printer_history
            WHERE printer_id = ? AND bucket_day = ? AND recorded_at >= ? AND recorded_at < ?
            LIMIT ?
            """;

    private static final RowMapper<PrinterEvent> EVENT_MAPPER = (row, rowNum) -> toEvent(row);

    private final CassandraTemplate cassandraTemplate;

    @Override
    public void save(PrinterEvent event) {
        var cql = cassandraTemplate.getCqlOperations();
        ResultSet claim = cql.queryForResultSet(CLAIM_EVENT,
                event.source(), event.eventId(), event.printerId(), event.recordedAt(), event.version(),
                event.attemptId(), event.sequence(), event.kind().name(), event.progress(), event.nozzleC(), event.bedC());

        if (!claim.wasApplied() && !event.equals(toEvent(claim.one()))) {
            throw new ApplicationException(ErrorCode.EVENT_CONFLICT);
        }

        // A crash after the claim must not prevent a replay from finishing this upsert.
        var day = LocalDate.ofInstant(event.recordedAt(), ZoneOffset.UTC);
        cql.execute(SAVE_HISTORY, event.printerId(), day, event.recordedAt(), event.source(), event.eventId(),
                event.version(), event.attemptId(), event.sequence(), event.kind().name(), event.progress(),
                event.nozzleC(), event.bedC());
    }

    @Override
    public List<PrinterEvent> findByDay(String printerId,
                                        LocalDate day,
                                        Instant from,
                                        Instant to,
                                        int limit) {
        return cassandraTemplate.getCqlOperations().query(FIND_BY_DAY, EVENT_MAPPER, printerId, day, from, to, limit);
    }

    private static PrinterEvent toEvent(Row row) {
        return new PrinterEvent(
                row.getInt("format_version"), row.getString("source_name"), row.getUuid("event_id"),
                row.getString("printer_id"), row.getUuid("attempt_id"), row.getLong("sequence_number"),
                row.getInstant("recorded_at"), PrinterEventKind.valueOf(row.getString("event_kind")),
                row.get("progress", Integer.class), row.get("nozzle_c", Double.class), row.get("bed_c", Double.class));
    }
}
