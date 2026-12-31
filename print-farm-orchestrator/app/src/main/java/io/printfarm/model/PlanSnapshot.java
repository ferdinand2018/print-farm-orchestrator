package io.printfarm.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class PlanSnapshot {

    @Id
    private Long revision;

    private String algorithm;
    private Instant createdAt;
    private byte[] compressedInput;
}
