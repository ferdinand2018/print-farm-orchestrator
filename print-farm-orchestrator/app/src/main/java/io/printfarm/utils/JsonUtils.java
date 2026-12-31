package io.printfarm.utils;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.enums.ErrorCode;
import lombok.experimental.UtilityClass;

import java.io.IOException;
import java.util.Objects;

import static io.printfarm.utils.ObjectMapperSingleton.JSON_OBJECT_MAPPER;

@UtilityClass
public class JsonUtils {

    public static <T> T parseStrict(String json, Class<T> type) {
        return parse(() -> JSON_OBJECT_MAPPER.readerFor(type)
                .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                .with(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .with(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                .readValue(json));
    }

    /**
     * Parses JSON into a concrete class.
     *
     * @param json JSON content
     * @param type target class
     * @param <T> target type
     * @return parsed object or {@code null} when JSON is {@code null}
     */
    public static <T> T parseJson(String json, Class<T> type) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readValue(json, type));
    }

    /**
     * Parses JSON into a generic type.
     *
     * @param json JSON content
     * @param type target generic type
     * @param <T> target type
     * @return parsed object or {@code null} when JSON is {@code null}
     */
    public static <T> T parseJson(String json, TypeReference<T> type) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readValue(json, type));
    }

    /**
     * Parses UTF-8 JSON bytes into a concrete class.
     *
     * @param json JSON content
     * @param type target class
     * @param <T> target type
     * @return parsed object or {@code null} when JSON is {@code null}
     */
    public static <T> T parseJson(byte[] json, Class<T> type) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readValue(json, type));
    }

    /**
     * Parses UTF-8 JSON bytes into a generic type.
     *
     * @param json JSON content
     * @param type target generic type
     * @param <T> target type
     * @return parsed object or {@code null} when JSON is {@code null}
     */
    public static <T> T parseJson(byte[] json, TypeReference<T> type) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readValue(json, type));
    }

    /**
     * Parses JSON without an explicitly specified target type.
     *
     * @param json JSON content
     * @param <T> target type
     * @return parsed object or {@code null} when JSON is {@code null}
     */
    public static <T> T parseJson(String json) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readValue(json, new TypeReference<T>() {
                }));
    }

    /**
     * Parses JSON into a tree.
     *
     * @param json JSON content
     * @return parsed tree or {@code null} when JSON is {@code null}
     */
    public static JsonNode parseJsonTree(String json) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.readTree(json));
    }

    /**
     * Creates an empty JSON object.
     *
     * @return mutable empty JSON object
     */
    public static ObjectNode emptyJsonObject() {
        return JSON_OBJECT_MAPPER.createObjectNode();
    }

    /**
     * Creates an empty JSON array.
     *
     * @return mutable empty JSON array
     */
    public static ArrayNode emptyJsonArray() {
        return JSON_OBJECT_MAPPER.createArrayNode();
    }

    /**
     * Converts an already parsed JSON tree to a concrete model.
     *
     * @param json JSON tree
     * @param type target class
     * @param <T> target type
     * @return converted object or {@code null} when the tree is {@code null}
     */
    public static <T> T convertJson(JsonNode json, Class<T> type) {
        return Objects.isNull(json)
                ? null
                : parse(() -> JSON_OBJECT_MAPPER.treeToValue(json, type));
    }

    /**
     * Converts an object to another JSON-compatible model.
     *
     * @param object source object
     * @param type target class
     * @param <T> target type
     * @return converted object or {@code null} when the source is {@code null}
     */
    public static <T> T convertJson(Object object, Class<T> type) {
        return Objects.isNull(object)
                ? null
                : JSON_OBJECT_MAPPER.convertValue(object, type);
    }

    /**
     * Serializes an object to JSON.
     *
     * @param object target object
     * @return JSON string or {@code null} when the object is {@code null}
     */
    public static String serialiseToJson(Object object) {
        return Objects.isNull(object)
                ? null
                : serialize(() -> JSON_OBJECT_MAPPER.writeValueAsString(object));
    }

    /**
     * Serializes an object to UTF-8 JSON bytes.
     *
     * @param object target object
     * @return JSON bytes or {@code null} when the object is {@code null}
     */
    public static byte[] serialiseToJsonBytes(Object object) {
        return Objects.isNull(object)
                ? null
                : serialize(() -> JSON_OBJECT_MAPPER.writeValueAsBytes(object));
    }

    private static <T> T parse(CodecOperation<T> action) {
        try {
            return action.execute();
        } catch (IOException e) {
            throw new ValidationException("Cannot parse input", e);
        }
    }

    private static <T> T serialize(CodecOperation<T> action) {
        try {
            return action.execute();
        } catch (IOException e) {
            throw new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR, e);
        }
    }

    @FunctionalInterface
    private interface CodecOperation<T> {

        T execute() throws IOException;
    }
}
