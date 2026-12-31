package io.printfarm.config;

import io.opentelemetry.context.propagation.ContextPropagators;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class TracingConfig {

    // Spans still share the local context across executors. No carrier imports or exports trace headers.
    @Bean
    ContextPropagators localContextPropagators() {
        return ContextPropagators.noop();
    }
}
