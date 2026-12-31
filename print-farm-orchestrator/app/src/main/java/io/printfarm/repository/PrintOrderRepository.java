package io.printfarm.repository;

import io.printfarm.model.PrintOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PrintOrderRepository extends JpaRepository<PrintOrder, UUID> {

    Optional<PrintOrder> findBySourceAndExternalId(String source, String externalId);
    List<PrintOrder> findAllByCancelledFalse();
}
