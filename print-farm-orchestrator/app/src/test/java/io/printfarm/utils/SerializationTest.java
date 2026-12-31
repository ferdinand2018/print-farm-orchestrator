package io.printfarm.utils;

import io.printfarm.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SerializationTest {

    @Test
    void sharedMappersHandleIsoTimeAndUtf8() {
        var value = new Payload("Plastic 220 °C", Instant.parse("2026-01-02T03:04:05Z"));
        var json = JsonUtils.serialiseToJson(value);
        assertThat(json).contains("2026-01-02T03:04:05Z");
        assertThat(JsonUtils.parseJson(json, Payload.class)).isEqualTo(value);
        assertThat(XmlUtils.parseXml(XmlUtils.serialiseToXmlBytes(value), Payload.class)).isEqualTo(value);
        assertThatThrownBy(() -> JsonUtils.parseStrict(json + "{}", Payload.class))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void requestValuesLimitListsAndExtractTypedFields() {
        var json = JsonUtils.parseJsonTree(JsonUtils.serialiseToJson(
                Map.of("codes", "PLA, PETG, PLA, ASA", "size", 200, "enabled", "yes")));
        assertThat(RequestValues.stringList(json, "codes", 2)).containsExactly("PLA", "PETG");
        assertThat(RequestValues.intValue(json, "size", 1, 100, 50)).isEqualTo(50);
        assertThat(RequestValues.boolValue(json, "enabled", false)).isTrue();
    }

    @Test
    void xmlDocumentRejectsDocumentTypeDeclarations() {
        var xml = "<!DOCTYPE test [<!ENTITY text 'ignored'>]><test>&text;</test>";
        assertThatThrownBy(() -> XmlUtils.parseXmlDocument(xml.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(SAXException.class);
        assertThatThrownBy(() -> XmlUtils.parseXml(xml, String.class)).isInstanceOf(ValidationException.class);
    }

    private record Payload(String code, Instant at) {
    }
}
