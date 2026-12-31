package io.printfarm.controllers;

import io.printfarm.api.telemetry.TelemetryApi;
import io.printfarm.api.telemetry.model.TelemetryReading;
import io.printfarm.exception.ApplicationException;
import io.printfarm.mapper.TelemetryMapper;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.service.TelemetryService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class TelemetryController implements TelemetryApi {

    private final TelemetryService service;
    private final TelemetryMapper mapper;
    private final Environment environment;

    @Override
    public ResponseEntity<List<TelemetryReading>> getTelemetry(String printerId,
                                                               OffsetDateTime from,
                                                               OffsetDateTime to,
                                                               Integer limit) {
        var result = service.history(printerId, from.toInstant(), to.toInstant(), limit == null ? 100 : limit);
        return ResponseEntity.ok(result.stream().map(mapper::toReading).toList());
    }

    @Override
    public ResponseEntity<Void> simulateTelemetry(TelemetryReading reading) {
        if (!environment.getProperty("app.demo.enabled", Boolean.class, false)
                || environment.getProperty("app.telemetry.enabled", Boolean.class, false)) {
            throw new ApplicationException(ErrorCode.NOT_FOUND);
        }
        service.accept(mapper.toEvent(reading));
        return ResponseEntity.noContent().build();
    }
}
