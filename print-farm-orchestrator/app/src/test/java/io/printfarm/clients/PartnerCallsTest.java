package io.printfarm.clients;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.printfarm.config.PartnerProperties;
import io.printfarm.exception.ApplicationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PartnerRequest;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.service.FailedRequestOutboxService;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static io.printfarm.constants.PartnerConstants.RESERVE;
import static io.printfarm.constants.PartnerConstants.WAREHOUSE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class PartnerCallsTest {

    private final FailedRequestOutboxService outbox = mock(FailedRequestOutboxService.class);
    private final PartnerRequest request = new PartnerRequest(WAREHOUSE, RESERVE, "<reserve/>", "key", true, false);
    private final PartnerCalls calls = partnerCalls();
    private final AtomicInteger attempts = new AtomicInteger();

    private PartnerCalls partnerCalls() {
        var config = new PartnerProperties();
        config.getWarehouse().getRetry().setDelay(Duration.ofMillis(1));
        config.getWarehouse().getRetry().setMaxAttempt(2);
        var registry = new SimpleMeterRegistry();
        return new PartnerCalls(registry, config, new FarmMetrics(registry), outbox);
    }

    @Test
    void allClientErrorsExceptRateLimitingArePermanent() {
        for (int status = 400; status < 500; status++) {
            assertThat(ErrorCode.fromPartnerStatus(status).isRetryable()).isEqualTo(status == 429);
        }
        for (int status = 500; status < 600; status++) {
            assertThat(ErrorCode.fromPartnerStatus(status).isRetryable()).isTrue();
        }
    }

    @Test
    void rejectedWarehouseRequestDoesNotOpenCircuit() {
        expectFailure(403, ErrorCode.PARTNER_REJECTED);
        assertThat(attempts.get()).isOne();
        assertThat(calls.execute(request, () -> "accepted")).isEqualTo("accepted");
        verifyNoInteractions(outbox);
    }

    @Test
    void exhaustedRetriesOpenCircuitAndKeepTheActualStatusInTheOutbox() {
        expectFailure(500, ErrorCode.EXTERNAL_SERVICE_ERROR);
        expectFailure(500, ErrorCode.SERVICE_UNAVAILABLE);
        assertThat(attempts.get()).isEqualTo(2);
        verify(outbox).save(request, 500, 2, "EXTERNAL_SERVICE_ERROR");
        verify(outbox).save(request, 503, 0, "SERVICE_UNAVAILABLE");
        verifyNoMoreInteractions(outbox);
    }

    @Test
    void aFailedReplayNeverCreatesAnotherOutboxRecord() {
        var read = new PartnerRequest(WAREHOUSE, "STATUS", "{}", "key", true, true);
        assertThatThrownBy(() -> calls.replay(read, () -> fail(504)))
                .isInstanceOfSatisfying(ApplicationException.class, failure ->
                        assertThat(failure.getErrorCode()).isEqualTo(ErrorCode.EXTERNAL_SERVICE_TIMEOUT));
        assertThat(attempts.get()).isEqualTo(2);
        verifyNoInteractions(outbox);
    }

    private void expectFailure(int status, ErrorCode expected) {
        assertThatThrownBy(() -> calls.execute(request, () -> fail(status)))
                .isInstanceOfSatisfying(ApplicationException.class, failure ->
                        assertThat(failure.getErrorCode()).isEqualTo(expected));
    }

    private String fail(int status) {
        attempts.incrementAndGet();
        throw new RestClientResponseException("Warehouse failed", status, "", null, null, null);
    }
}
