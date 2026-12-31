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

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "printer")
public class Printer {

    @Id
    private String id;

    private String kind;
    private int widthMm;
    private int depthMm;
    private int heightMm;
    private int nozzleMicrons;
    private String material;
    private String color;
    private String spoolId;
    private boolean online;
    private Instant lastSeen;
}
