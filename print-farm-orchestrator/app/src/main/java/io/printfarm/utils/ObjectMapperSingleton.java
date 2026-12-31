package io.printfarm.utils;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.dataformat.xml.XmlFactory;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import lombok.experimental.UtilityClass;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;

@UtilityClass
public class ObjectMapperSingleton {

    public static final JsonMapper JSON_OBJECT_MAPPER =
            JsonMapper.builder()
                    .defaultPropertyInclusion(
                            JsonInclude.Value.construct(
                                    JsonInclude.Include.ALWAYS,
                                    JsonInclude.Include.ALWAYS))
                    .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                    .findAndAddModules()
                    .build();

    public static final XmlMapper XML_OBJECT_MAPPER = buildXmlMapper();

    private static XmlMapper buildXmlMapper() {
        XMLInputFactory inputFactory = XMLInputFactory.newFactory();
        setXmlProperty(inputFactory, XMLInputFactory.SUPPORT_DTD, false);
        setXmlProperty(inputFactory, "javax.xml.stream.isSupportingExternalEntities", false);
        setXmlProperty(inputFactory, XMLConstants.ACCESS_EXTERNAL_DTD, "");
        setXmlProperty(inputFactory, XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");

        XmlFactory xmlFactory = XmlFactory.builder()
                .xmlInputFactory(inputFactory)
                .build();

        return XmlMapper.builder(xmlFactory)
                .defaultPropertyInclusion(
                        JsonInclude.Value.construct(
                                JsonInclude.Include.NON_NULL,
                                JsonInclude.Include.NON_NULL))
                .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .findAndAddModules()
                .build();
    }

    private static void setXmlProperty(XMLInputFactory inputFactory,
                                       String name,
                                       Object value) {

        try {
            inputFactory.setProperty(name, value);
        } catch (IllegalArgumentException ignored) {
            // Not every StAX implementation exposes all optional security properties.
        }
    }
}
