package io.printfarm.config;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLogFormatter;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static io.printfarm.constants.LogFields.SPAN_ID;
import static io.printfarm.constants.LogFields.TRACE_ID;

public final class FarmLogFormatter implements StructuredLogFormatter<ILoggingEvent> {

    private static final Set<String> RESERVED = Set.of(TRACE_ID, SPAN_ID, "mdc", "@timestamp", "level",
            "logger_name", "thread_name", "message", "stack_trace");
    private final JsonWriter<ILoggingEvent> writer = JsonWriter.<ILoggingEvent>of(members -> {
        members.add("@timestamp", event -> event.getInstant().toString());
        members.add("level", event -> event.getLevel().toString());
        members.add("logger_name", ILoggingEvent::getLoggerName);
        members.add("thread_name", ILoggingEvent::getThreadName);
        members.add("message", ILoggingEvent::getFormattedMessage);
        members.add("mdc", ILoggingEvent::getMDCPropertyMap);
        members.addMapEntries(FarmLogFormatter::fields);
        members.add("stack_trace", event -> event.getThrowableProxy() == null
                ? null : ThrowableProxyUtil.asString(event.getThrowableProxy())).whenNotNull();
    }).withNewLineAtEnd();

    @Override
    public String format(ILoggingEvent event) {
        return writer.writeToString(event);
    }

    private static Map<String, Object> fields(ILoggingEvent event) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (event.getKeyValuePairs() != null) {
            event.getKeyValuePairs().stream()
                    .filter(pair -> !RESERVED.contains(pair.key))
                    .forEach(pair -> fields.put(pair.key, pair.value));
        }
        return fields;
    }
}
