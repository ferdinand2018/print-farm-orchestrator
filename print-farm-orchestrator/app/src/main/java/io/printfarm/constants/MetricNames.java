package io.printfarm.constants;

import lombok.experimental.UtilityClass;

@UtilityClass
public class MetricNames {

    public static final String ATTEMPT_TRANSITIONS = "farm.attempt.transitions";
    public static final String DELAY_MINUTES = "farm.delay.minutes";
    public static final String FLAGS_READS = "farm.flags.reads";
    public static final String ORDERS_CREATED = "farm.orders.created";
    public static final String OUTBOX_OPERATIONS = "farm.outbox.operations";
    public static final String PARTNER_OPERATIONS = "farm.partner.operations";
    public static final String PARTNER_RETRIES = "farm.partner.retries";
    public static final String PARTS = "farm.parts";
    public static final String PLANNING = "farm.planning";
    public static final String REST_RESPONSES = "farm.rest.responses";
    public static final String SHADOW_DELAY_MINUTES = "farm.shadow.delay.minutes";
    public static final String TELEMETRY_DLT = "print.farm.telemetry.dlt";
    public static final String TELEMETRY_PROCESSED = "print.farm.telemetry.processed";
    public static final String TELEMETRY_PROCESSING = "print.farm.telemetry.processing";
    public static final String TELEMETRY_REJECTED = "print.farm.telemetry.rejected";
    public static final String WAREHOUSE_REQUEST = "farm.warehouse.request";
}
