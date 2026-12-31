package io.printfarm.exception;

import io.printfarm.model.enums.ErrorCode;
import lombok.Getter;

@Getter
public class ApplicationException extends RuntimeException {

    private final ErrorCode errorCode;

    public ApplicationException(ErrorCode errorCode) {
        this(errorCode, null);
    }

    public ApplicationException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getDescription(), cause);
        this.errorCode = errorCode;
    }

    public int getStatus() {
        return errorCode.getHttpStatus();
    }

    public boolean isRetryable() {
        return errorCode.isRetryable();
    }
}
