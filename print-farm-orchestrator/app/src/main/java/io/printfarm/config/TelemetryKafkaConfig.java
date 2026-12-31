package io.printfarm.config;

import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.message.DeadLetterProducer;
import io.printfarm.metrics.FarmMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.kafka.ConcurrentKafkaListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "true")
public class TelemetryKafkaConfig {

    @Bean
    ConcurrentKafkaListenerContainerFactory<Object, Object> telemetryListenerFactory(ConcurrentKafkaListenerContainerFactoryConfigurer configurer,
                                                                                     ConsumerFactory<Object, Object> consumerFactory,
                                                                                     KafkaTemplate<Object, Object> template,
                                                                                     FarmMetrics meters) {

        var factory = new ConcurrentKafkaListenerContainerFactory<Object, Object>();
        configurer.configure(factory, consumerFactory);
        factory.setBatchListener(true);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.BATCH);
        factory.getContainerProperties().setObservationEnabled(true);

        factory.setCommonErrorHandler(errorHandler(new DeadLetterProducer(template), meters));
        return factory;
    }

    private DefaultErrorHandler errorHandler(DeadLetterProducer dlt, FarmMetrics meters) {
        var handler = new DefaultErrorHandler((record, error) -> {
            dlt.accept(record, error);
            log.warn("Printer event forwarded to DLT. topic={} partition={} offset={}",
                    record.topic(), record.partition(), record.offset());
            meters.deadLetter();
        }, new FixedBackOff(1_000L, 2L));
        handler.setSeekAfterError(false);
        handler.addNotRetryableExceptions(ValidationException.class);
        handler.setBackOffFunction((record, error) -> shouldRetry(error) ? null : new FixedBackOff(0, 0));
        return handler;
    }

    private boolean shouldRetry(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ValidationException) {
                return false;
            }
            if (cause instanceof ApplicationException application) {
                return application.isRetryable();
            }
        }
        return true;
    }
}
