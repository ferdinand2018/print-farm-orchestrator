package io.printfarm.model;

import jakarta.persistence.Entity;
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
@Table(name = "print_order")
public class PrintOrder {

    @Id
    private UUID id;

    private String source;
    private String externalId;
    private String model;
    private String material;
    private String color;
    private int quantity;
    private Instant dueAt;
    private boolean urgent;
    private Instant createdAt;
    private int accepted;
    private boolean cancelled;
    private String reason;
}
