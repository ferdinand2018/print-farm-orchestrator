package io.printfarm.model.soap.warehouse;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import lombok.Getter;

@Getter
@XmlRootElement(name = "ReservationResponse")
@XmlAccessorType(XmlAccessType.FIELD)
public class ReservationResponse {

    private String attemptId;
    private String state;
    private String spoolId;
    private Integer reservedGrams;
    private Integer usedGrams;
}
