package io.printfarm.aop;

import io.printfarm.api.orders.model.ErrorResponse;
import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.model.enums.ErrorCode;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.convert.ConversionFailedException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.NoSuchElementException;
import java.util.concurrent.CompletionException;

import static io.printfarm.constants.LogFields.STATUS_CODE;

@Slf4j
@Component
public class ErrorResponses {

    public ResponseEntity<ErrorResponse> response(Exception failure) {
        Exception cause = unwrap(failure);
        ErrorCode error = resolve(cause);
        logFailure(cause, error);
        var body = new ErrorResponse().status(error.getHttpStatus())
                .code(error.name()).errorCode(error.getCode()).message(error.getDescription())
                .timestamp(OffsetDateTime.now(ZoneOffset.UTC));
        return ResponseEntity.status(error.getHttpStatus()).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private Exception unwrap(Exception failure) {
        while (failure instanceof CompletionException && failure.getCause() instanceof Exception cause) {
            failure = cause;
        }
        return failure;
    }

    private ErrorCode resolve(Exception failure) {
        return switch (failure) {
            case ValidationException e -> e.getErrorCode();
            case ApplicationException e -> e.getErrorCode();
            case HttpMessageNotReadableException e -> ErrorCode.INVALID_REQUEST;
            case BindException e -> ErrorCode.INVALID_REQUEST;
            case MethodArgumentTypeMismatchException e -> ErrorCode.INVALID_REQUEST;
            case HandlerMethodValidationException e -> ErrorCode.INVALID_REQUEST;
            case ServletRequestBindingException e -> ErrorCode.INVALID_REQUEST;
            case ConstraintViolationException e -> ErrorCode.INVALID_REQUEST;
            case ConversionFailedException e -> ErrorCode.INVALID_REQUEST;
            case NoSuchElementException e -> ErrorCode.NOT_FOUND;
            case OptimisticLockingFailureException e -> ErrorCode.PLAN_VERSION_CONFLICT;
            case org.springframework.web.ErrorResponse e -> fromHttpStatus(e.getStatusCode().value());
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    private ErrorCode fromHttpStatus(int status) {
        return switch (status) {
            case 400 -> ErrorCode.INVALID_REQUEST;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> ErrorCode.NOT_ACCEPTABLE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 429 -> ErrorCode.RATE_LIMIT_EXCEEDED;
            case 503 -> ErrorCode.SERVICE_UNAVAILABLE;
            default -> ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    private void logFailure(Exception cause, ErrorCode error) {
        var entry = error.getHttpStatus() >= 500 ? log.atError() : log.atWarn();
        entry.addKeyValue(STATUS_CODE, error.getHttpStatus())
                .addKeyValue("errorCode", error.getCode())
                .addKeyValue("code", error.name())
                .addKeyValue("exception", cause.getClass().getSimpleName())
                .log("REST operation failed");
    }
}
