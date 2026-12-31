package io.printfarm.exception;

import io.printfarm.model.enums.ErrorCode;

public class ValidationException extends IllegalArgumentException {

    public ValidationException(String message) {
        super(message);
    }

    public ValidationException(String message, Throwable cause) {
        super(message, cause);
    }

    public ErrorCode getErrorCode() {
        return ErrorCode.INVALID_REQUEST;
    }
}
