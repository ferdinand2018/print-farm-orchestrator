package io.printfarm.utils;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.experimental.UtilityClass;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@UtilityClass
public class RequestValues {

    public static int intValue(JsonNode body,
                               String name,
                               int minimum,
                               int maximum,
                               int fallback) {
        int value = parsedInt(body, name, fallback);
        return value >= minimum && value <= maximum ? value : fallback;
    }

    public static int intValueAtLeast(JsonNode body,
                                      String name,
                                      int minimum,
                                      int fallback) {
        int value = parsedInt(body, name, fallback);
        return value >= minimum ? value : fallback;
    }

    private static int parsedInt(JsonNode body,
                                 String name,
                                 int fallback) {
        if (body == null || !body.has(name) || body.get(name).isNull()) {
            return fallback;
        }
        try {
            return Integer.parseInt(body.get(name).asText());
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    public static boolean boolValue(JsonNode body,
                                    String name,
                                    boolean fallback) {
        if (body == null || !body.has(name) || body.get(name).isNull()) {
            return fallback;
        }
        JsonNode value = body.get(name);
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = value.asText("").toLowerCase(Locale.ROOT);
        if (text.isBlank()) {
            return fallback;
        }
        return Set.of("true", "1", "yes", "on").contains(text);
    }

    public static String stringValue(JsonNode body,
                                     String name,
                                     String fallback) {
        if (body == null || !body.has(name) || body.get(name).isNull()) {
            return fallback;
        }
        return body.get(name).asText("");
    }

    public static List<String> stringList(JsonNode body,
                                          String name,
                                          int maximum) {
        return stringListInternal(body, name, maximum);
    }

    public static List<String> stringList(JsonNode body, String name) {
        return stringListInternal(body, name, Integer.MAX_VALUE);
    }

    public static List<String> optionalStringList(JsonNode body,
                                                  String name,
                                                  List<String> fallback,
                                                  int maximum) {
        return body != null && body.has(name) ? stringList(body, name, maximum) : fallback;
    }

    public static List<String> optionalStringList(JsonNode body,
                                                  String name,
                                                  List<String> fallback) {
        return body != null && body.has(name) ? stringList(body, name) : fallback;
    }

    private static List<String> stringListInternal(JsonNode body,
                                                   String name,
                                                   int maximum) {
        if (body == null || !body.has(name) || body.get(name).isNull()) {
            return List.of();
        }
        JsonNode value = body.get(name);
        LinkedHashSet<String> result = new LinkedHashSet<>();
        if (value.isArray()) {
            for (JsonNode item : value) {
                add(result, item.asText(""), maximum);
            }
        } else {
            for (String item : value.asText("").split("[\\s,;]+")) {
                add(result, item, maximum);
            }
        }
        return List.copyOf(new ArrayList<>(result));
    }

    private static void add(Set<String> target,
                            String value,
                            int maximum) {
        if (target.size() >= maximum) {
            return;
        }
        String safe = value == null ? "" : value.trim();
        if (!safe.isBlank()) {
            target.add(safe);
        }
    }
}
