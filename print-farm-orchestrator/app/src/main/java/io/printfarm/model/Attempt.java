package io.printfarm.model;

import io.printfarm.model.enums.Stage;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "print_attempt")
public class Attempt {

    @Id
    private UUID id;

    private UUID orderId;
    private String printerId;
    private String profileId;
    private String spoolId;
    private String fileName;
    private int pieces;
    private int grams;
    private Instant startAt;
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    private Stage state;

    private int progress;
    private Integer accepted;
    private Integer usedGrams;
    private long lastSequence;
    private String eventSource;
}
