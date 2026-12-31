package io.printfarm.repository;

import io.printfarm.model.Spool;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface SpoolRepository extends JpaRepository<Spool, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Spool s where s.id = :id")
    Optional<Spool> acquire(String id);
}
