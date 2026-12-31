package io.printfarm.repository;

import io.printfarm.model.PrintProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PrintProfileRepository extends JpaRepository<PrintProfile, String> {
}
