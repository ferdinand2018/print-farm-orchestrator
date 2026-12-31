package io.printfarm.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "print_profile")
public class PrintProfile {

    @Id
    private String id;

    private String model;
    private String kind;
    private int widthMm;
    private int depthMm;
    private int heightMm;
    private int nozzleMicrons;
    private String material;
    private int pieces;
    private int grams;
    private int durationMinutes;
    private String fileName;
}
