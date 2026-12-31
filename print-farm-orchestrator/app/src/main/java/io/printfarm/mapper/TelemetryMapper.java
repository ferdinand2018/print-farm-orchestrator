package io.printfarm.mapper;

import io.printfarm.api.telemetry.model.TelemetryReading;
import io.printfarm.model.PrinterEvent;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface TelemetryMapper {

    TelemetryReading toReading(PrinterEvent event);

    PrinterEvent toEvent(TelemetryReading reading);

    default OffsetDateTime toUtc(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }

    default Instant toInstant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
