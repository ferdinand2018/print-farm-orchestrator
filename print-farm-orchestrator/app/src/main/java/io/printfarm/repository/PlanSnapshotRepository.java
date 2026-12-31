package io.printfarm.repository;

import io.printfarm.model.PlanSnapshot;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PlanSnapshotRepository extends JpaRepository<PlanSnapshot, Long> {
}
