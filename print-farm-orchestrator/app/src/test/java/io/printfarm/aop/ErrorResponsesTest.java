package io.printfarm.aop;

import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.utils.JsonUtils;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.CompletionException;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorResponsesTest {

    private final ErrorResponses responses = new ErrorResponses();

    @Test
    void everyApplicationErrorUsesItsOwnPublicContract() {
        assertThat(ErrorCode.values()).extracting(ErrorCode::getCode).doesNotHaveDuplicates();
        for (ErrorCode code : ErrorCode.values()) {
            var result = responses.response(new CompletionException(new ApplicationException(code)));
            var body = result.getBody();
            assertThat(result.getStatusCode().value()).isEqualTo(code.getHttpStatus());
            assertThat(body).isNotNull();
            assertThat(body.getErrorCode()).isEqualTo(code.getCode());
            assertThat(body.getCode()).isEqualTo(code.name());
            assertThat(body.getMessage()).isEqualTo(code.getDescription());
            assertThat(body.getTimestamp()).isNotNull();
        }
    }

    @Test
    void hidesInternalMessagesAndContextOnUnexpectedFailure() {
        try (var trace = MDC.putCloseable("traceId", "private-trace");
             var span = MDC.putCloseable("spanId", "private-span")) {
            var result = responses.response(new IllegalStateException("private details"));
            assertThat(result.getStatusCode().value()).isEqualTo(500);
            assertThat(result.getHeaders().keySet()).containsExactly("Content-Type");
            assertThat(JsonUtils.serialiseToJson(result.getBody()))
                    .doesNotContain("private", "traceId", "spanId", "exception", "stackTrace");
        }
    }

    @Test
    void invalidInputDoesNotEchoTheSubmittedValue() {
        var response = responses.response(new ValidationException("private value"));
        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody().getCode()).isEqualTo("INVALID_REQUEST");
        assertThat(response.getBody().getMessage()).doesNotContain("private");
    }
}
