package io.printfarm.model.soap.orders;

import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlRootElement;
import jakarta.xml.bind.annotation.XmlType;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

public final class OrderMessages {

    public static final String NAMESPACE = io.printfarm.constants.FarmConstants.ORDERS_NAMESPACE;

    private OrderMessages() {
    }

    @XmlRootElement(name = "SubmitPrintOrderRequest")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class SubmitRequest {

        public String source;
        public String externalId;
        public String model;
        public String material;
        public String color;
        public String quantity;
        public String dueAt;
        public boolean urgent;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @XmlRootElement(name = "SubmitPrintOrderResponse")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class SubmitResponse {

        public String id;
    }

    @XmlRootElement(name = "GetOrderStatusRequest")
    @XmlAccessorType(XmlAccessType.FIELD)
    public static class StatusRequest {

        public String id;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @XmlRootElement(name = "GetOrderStatusResponse")
    @XmlAccessorType(XmlAccessType.FIELD)
    @XmlType(propOrder = {"id", "state", "accepted", "remaining", "forecast"})
    public static class StatusResponse {

        public String id;
        public String state;
        public int accepted;
        public int remaining;
        public String forecast;
    }
}
