package io.printfarm.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.printfarm.utils.ObjectMapperSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

@Configuration(proxyBeanMethods = false)
public class SerializationConfig {

    // REST accepts only declared request fields. External clients may opt into additional response fields.
    @Bean
    @Primary
    public ObjectMapper httpObjectMapper() {
        return ObjectMapperSingleton.JSON_OBJECT_MAPPER.copy()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }
}
