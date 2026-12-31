package io.printfarm.repository;

import io.printfarm.model.Attempt;
import io.printfarm.model.enums.Stage;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AttemptRepository extends JpaRepository<Attempt, UUID> {

    List<Attempt> findAllByOrderIdOrderByStartAt(UUID orderId);
    List<Attempt> findAllByStateIn(Collection<Stage> stages);
    List<Attempt> findAllByPrinterIdAndStateIn(String printerId, Collection<Stage> stages);
}
