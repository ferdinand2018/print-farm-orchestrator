package io.printfarm.constants;

import lombok.experimental.UtilityClass;

@UtilityClass
public class FarmConstants {

    public static final String PRINTER_LISTENER = "printer-telemetry";
    public static final String TELEMETRY_FACTORY = "telemetryListenerFactory";
    public static final String TOPIC_TELEMETRY = "${app.telemetry.topic:printer.telemetry}";
    public static final String TOPIC_EVENTS = "${app.telemetry.events-topic:printer.events}";
    public static final String TELEMETRY_GROUP = "${app.telemetry.group-id:print-farm-telemetry}";
    public static final String DLT_SUFFIX = ".DLT";
    public static final String OUTBOX_KAFKA = "kafka";
    public static final String ORDER_TOPIC = "${app.events.topic:farm.orders}";
    public static final String VALKEY_PLAN_LIMIT = "farm:plan:rate";
    public static final String PROFILE_CACHE = "profiles";
    public static final String ORDER_CREATED = "ORDER_CREATED";
    public static final String ORDER_CANCELLED = "ORDER_CANCELLED";
    public static final String ORDER_COMPLETED = "ORDER_COMPLETED";
    public static final String PLAN_CONFIRMED = "PLAN_CONFIRMED";
    public static final String INSPECTED = "INSPECTED";
    public static final String SLACK_ALGORITHM = "slack";
    public static final String DEADLINE_ALGORITHM = "deadline";
    public static final String ORDERS_NAMESPACE = "urn:printfarm:orders:v1";
    public static final String WAREHOUSE_NAMESPACE = "urn:printfarm:warehouse:v1";
    public static final String EXECUTOR_PARTNERS = "partnerExecutor";
    public static final String EXECUTOR_PLANNING = "planningExecutor";
    public static final String EXECUTOR_TELEMETRY = "telemetryExecutor";
}
