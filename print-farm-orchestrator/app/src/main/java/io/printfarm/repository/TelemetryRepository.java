package io.printfarm.repository;

import io.printfarm.model.PrinterEvent;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface TelemetryRepository {

    void save(PrinterEvent event);

    List<PrinterEvent> findByDay(String printerId,
                                 LocalDate day,
                                 Instant from,
                                 Instant to,
                                 int limit);
}
