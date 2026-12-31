package io.printfarm.utils;

import com.fasterxml.jackson.core.type.TypeReference;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.enums.ErrorCode;
import lombok.experimental.UtilityClass;
import org.w3c.dom.Document;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Objects;
import javax.xml.parsers.DocumentBuilderFactory;

import static io.printfarm.utils.ObjectMapperSingleton.XML_OBJECT_MAPPER;

@UtilityClass
public class XmlUtils {

    /**
     * Parses XML into a concrete class.
     *
     * @param xml XML content
     * @param type target class
     * @param <T> target type
     * @return parsed object or {@code null} when XML is {@code null}
     */
    public static <T> T parseXml(String xml, Class<T> type) {
        return Objects.isNull(xml)
                ? null
                : parse(() -> XML_OBJECT_MAPPER.readValue(xml, type));
    }

    /**
     * Parses UTF-8 XML bytes into a concrete class.
     *
     * @param xml XML content
     * @param type target class
     * @param <T> target type
     * @return parsed object or {@code null} when XML is {@code null}
     */
    public static <T> T parseXml(byte[] xml, Class<T> type) {
        return Objects.isNull(xml)
                ? null
                : parse(() -> XML_OBJECT_MAPPER.readValue(xml, type));
    }

    /**
     * Parses XML into a generic type.
     *
     * @param xml XML content
     * @param type target generic type
     * @param <T> target type
     * @return parsed object or {@code null} when XML is {@code null}
     */
    public static <T> T parseXml(String xml, TypeReference<T> type) {
        return Objects.isNull(xml)
                ? null
                : parse(() -> XML_OBJECT_MAPPER.readValue(xml, type));
    }

    /**
     * Parses UTF-8 XML bytes into a generic type.
     *
     * @param xml XML content
     * @param type target generic type
     * @param <T> target type
     * @return parsed object or {@code null} when XML is {@code null}
     */
    public static <T> T parseXml(byte[] xml, TypeReference<T> type) {
        return Objects.isNull(xml)
                ? null
                : parse(() -> XML_OBJECT_MAPPER.readValue(xml, type));
    }

    /**
     * Parses XML without an explicitly specified target type.
     *
     * @param xml XML content
     * @param <T> target type
     * @return parsed object or {@code null} when XML is {@code null}
     */
    public static <T> T parseXml(String xml) {
        return Objects.isNull(xml)
                ? null
                : parse(() -> XML_OBJECT_MAPPER.readValue(xml, new TypeReference<T>() {
                }));
    }

    /**
     * Parses XML bytes into a secure DOM document.
     *
     * <p>This method is intended for XML contracts that contain mixed text and nested
     * markup, which cannot be represented losslessly as scalar model fields.</p>
     *
     * @param xml XML content
     * @return parsed DOM document or {@code null} when XML is {@code null}
     * @throws Exception when XML cannot be parsed
     */
    public static Document parseXmlDocument(byte[] xml) throws Exception {
        if (Objects.isNull(xml)) {
            return null;
        }

        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(javax.xml.XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        setFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true);
        setFeature(factory, "http://xml.org/sax/features/external-general-entities", false);
        setFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false);
        setFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
    }

    /**
     * Serializes an object to XML.
     *
     * @param object target object
     * @return XML string or {@code null} when the object is {@code null}
     */
    public static String serialiseToXml(Object object) {
        return Objects.isNull(object)
                ? null
                : serialize(() -> XML_OBJECT_MAPPER.writeValueAsString(object));
    }

    /**
     * Serializes an object to UTF-8 XML bytes.
     *
     * @param object target object
     * @return XML bytes or {@code null} when the object is {@code null}
     */
    public static byte[] serialiseToXmlBytes(Object object) {
        return Objects.isNull(object)
                ? null
                : serialize(() -> XML_OBJECT_MAPPER.writeValueAsBytes(object));
    }

    private static void setFeature(DocumentBuilderFactory factory,
                                   String feature,
                                   boolean enabled) {

        try {
            factory.setFeature(feature, enabled);
        } catch (Exception ignored) {
            // Optional XML parser feature is unavailable in the active implementation.
        }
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
