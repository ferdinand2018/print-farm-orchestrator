package io.printfarm.repository;

import io.printfarm.model.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    @Query("select b.spoolId from Booking b where b.id = :id")
    String spoolId(UUID id);
}
