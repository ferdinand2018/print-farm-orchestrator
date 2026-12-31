package io.printfarm.model.soap.warehouse;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
@XmlRootElement(name = "ReservationRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@XmlType(propOrder = {"operation", "attemptId", "spoolId", "grams"})
public class ReservationRequest {

    private String operation;
    private String attemptId;
    private String spoolId;
    private Integer grams;
}
