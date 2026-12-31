package io.printfarm.repository;

import io.printfarm.model.Printer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

public interface PrinterRepository extends JpaRepository<Printer, String> {

    @Modifying
    @Query("update Printer p set p.lastSeen = :time where p.id = :id and (p.lastSeen is null or p.lastSeen < :time)")
    int heartbeat(String id, Instant time);
}
