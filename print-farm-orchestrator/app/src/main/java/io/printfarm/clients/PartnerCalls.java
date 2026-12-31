package io.printfarm.clients;

import feign.FeignException;
import feign.RetryableException;
import io.github.resilience4j.bulkhead.BulkheadConfig;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.bulkhead.BulkheadRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedBulkheadMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedRetryMetrics;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import io.printfarm.config.PartnerProperties;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PartnerRequest;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.service.FailedRequestOutboxService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.ws.client.WebServiceIOException;
import org.springframework.ws.client.WebServiceTransportException;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static io.printfarm.constants.LogFields.OPERATION;
import static io.printfarm.constants.LogFields.STATUS_CODE;
import static io.printfarm.constants.LogFields.SYSTEM;
import static io.printfarm.constants.PartnerConstants.CATALOG;
import static io.printfarm.constants.PartnerConstants.PRINTER;
import static io.printfarm.constants.PartnerConstants.PRINTER_START;
import static io.printfarm.constants.PartnerConstants.WAREHOUSE;

@Slf4j
public class PartnerCalls {

    private final CircuitBreakerRegistry breakers = CircuitBreakerRegistry.ofDefaults();
    private final RetryRegistry retries = RetryRegistry.ofDefaults();
    private final BulkheadRegistry bulkheads = BulkheadRegistry.ofDefaults();
    private final FarmMetrics metrics;
    private final FailedRequestOutboxService outbox;

    public PartnerCalls(MeterRegistry meters,
                        PartnerProperties properties,
                        FarmMetrics metrics,
                        FailedRequestOutboxService outbox) {
        this.metrics = metrics;
        this.outbox = outbox;
        Map.of(PRINTER, properties.getPrinter(), CATALOG, properties.getCatalog(), WAREHOUSE, properties.getWarehouse())
                .forEach(this::configure);
        TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(breakers).bindTo(meters);
        TaggedRetryMetrics.ofRetryRegistry(retries).bindTo(meters);
        TaggedBulkheadMetrics.ofBulkheadRegistry(bulkheads).bindTo(meters);
    }

    private void configure(String system, PartnerProperties.Endpoint config) {
        retries.retry(system, RetryConfig.custom()
                .maxAttempts(config.getRetry().getMaxAttempt())
                .waitDuration(config.getRetry().getDelay())
                .retryOnException(PartnerCalls::transientFailure)
                .build());
        // A failed logical call means the entire retry budget has already been exhausted.
        breakers.circuitBreaker(system, CircuitBreakerConfig.custom()
                .slidingWindowSize(1)
                .minimumNumberOfCalls(1)
                .failureRateThreshold(100)
                .waitDurationInOpenState(config.getCircuitBreaker().getOpenDuration())
                .permittedNumberOfCallsInHalfOpenState(1)
                .ignoreException(error -> !transientFailure(error))
                .build());
        bulkheads.bulkhead(system, BulkheadConfig.custom()
                .maxConcurrentCalls(config.getMaxConcurrentCalls())
                .maxWaitDuration(Duration.ZERO)
                .build());
    }

    <T> T execute(PartnerRequest request, Supplier<T> call) {
        return execute(request, call, false);
    }

    <T> T replay(PartnerRequest request, Supplier<T> call) {
        if (!request.replayable()) {
            throw new ValidationException("This operation requires reconciliation");
        }
        return execute(request, call, true);
    }

    private <T> T execute(PartnerRequest request,
                          Supplier<T> call,
                          boolean replay) {
        String system = request.system();
        var attempts = new AtomicInteger();
        Supplier<T> counted = () -> {
            attempts.incrementAndGet();
            return call.get();
        };
        try {
            T result = bulkheads.bulkhead(system).executeSupplier(() ->
                    breakers.circuitBreaker(system).executeSupplier(() ->
                            request.retrySafe() ? retries.retry(system).executeSupplier(counted) : counted.get()));
            int status = PRINTER_START.equals(request.operation()) ? 204 : 200;
            metrics.partner(system, request.operation(), status, attempts.get(), replay ? "replayed" : "success");
            return result;
        } catch (RuntimeException failure) {
            throw recordFailure(request, failure, attempts.get(), replay);
        }
    }

    private RuntimeException recordFailure(PartnerRequest request,
                                           RuntimeException failure,
                                           int attempts,
                                           boolean replay) {
        if (failure instanceof ValidationException validation) {
            return validation;
        }
        boolean blocked = failure instanceof CallNotPermittedException || failure instanceof BulkheadFullException;
        ErrorCode code = classify(failure);
        int status = blocked ? code.getHttpStatus() : responseCode(failure);
        metrics.partner(request.system(), request.operation(), status, attempts,
                blocked ? "blocked" : code.isRetryable() ? "failed" : "rejected");
        log.atWarn().addKeyValue(SYSTEM, request.system()).addKeyValue(OPERATION, request.operation())
                .addKeyValue(STATUS_CODE, status).addKeyValue("attempts", attempts)
                .addKeyValue("replay", replay).addKeyValue("reason", code.name())
                .addKeyValue("errorCode", code.getCode()).log("Partner request failed");
        if (code.isRetryable() && !replay) {
            outbox.save(request, status, attempts, code.name());
        }
        return failure instanceof ApplicationException application ? application : new ApplicationException(code, failure);
    }

    private static boolean transientFailure(Throwable failure) {
        return classify(failure).isRetryable();
    }

    private static ErrorCode classify(Throwable failure) {
        int status = responseCode(failure);
        if (status > 0) {
            return ErrorCode.fromPartnerStatus(status);
        }
        if (failure instanceof ApplicationException application) {
            return application.getErrorCode();
        }
        if (failure instanceof CallNotPermittedException || failure instanceof BulkheadFullException) {
            return ErrorCode.SERVICE_UNAVAILABLE;
        }
        if (failure instanceof RetryableException || (failure instanceof WebServiceIOException
                && !(failure instanceof WebServiceTransportException))) {
            return ErrorCode.EXTERNAL_SERVICE_ERROR;
        }
        return ErrorCode.INVALID_PARTNER_RESPONSE;
    }

    private static int responseCode(Throwable failure) {
        return switch (failure) {
            case FeignException feign -> Math.max(0, feign.status());
            case RestClientResponseException http -> http.getStatusCode().value();
            default -> 0;
        };
    }
}
