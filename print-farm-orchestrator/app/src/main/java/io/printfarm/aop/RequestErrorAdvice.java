package io.printfarm.aop;

import io.printfarm.api.orders.model.ErrorResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Argument binding, conversion and @Valid can fail before the controller proxy is entered.
@RestControllerAdvice
@RequiredArgsConstructor
public class RequestErrorAdvice {

    private final ErrorResponses errors;

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handle(Exception exception) {
        return errors.response(exception);
    }
}
