package io.printfarm.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** Stable public error identifiers. Retryability applies only to operations that are safe to repeat. */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {
    INVALID_REQUEST(1001, 400, "Check the request body and parameters", false),
    DUPLICATE_PRINTER(1002, 409, "The printer already exists", false),
    DUPLICATE_PROFILE(1003, 409, "The print profile already exists", false),
    ORDER_CONFLICT(1402, 409, "The order reference is already in use with different data", false),
    INVALID_ORDER_STATE(1403, 409, "The operation is not allowed in the current order state", false),
    NOT_FOUND(1404, 404, "Resource not found", false),
    METHOD_NOT_ALLOWED(1405, 405, "HTTP method not allowed", false),
    NOT_ACCEPTABLE(1406, 406, "No acceptable response format", false),
    INVALID_ATTEMPT_STATE(1407, 409, "The operation is not allowed in the current attempt state", false),
    EVENT_CONFLICT(1408, 409, "The event identifier is already in use with different data", false),
    PLAN_VERSION_CONFLICT(1409, 409, "The plan is stale or has already been applied", false),
    ORDER_NOT_FOUND(1410, 404, "Order not found", false),
    PRINTER_NOT_FOUND(1411, 404, "Printer not found", false),
    ATTEMPT_NOT_FOUND(1412, 404, "Print attempt not found", false),
    UNSUPPORTED_MEDIA_TYPE(1415, 415, "Unsupported request format", false),
    RATE_LIMIT_EXCEEDED(1429, 429, "Rate limit exceeded", true),
    INTERNAL_SERVER_ERROR(1500, 500, "Internal server error", false),
    EXTERNAL_SERVICE_ERROR(1502, 502, "External service failed", true),
    SERVICE_UNAVAILABLE(1503, 503, "Service temporarily unavailable", true),
    EXTERNAL_SERVICE_TIMEOUT(1504, 504, "External service timed out", true),
    PARTNER_REJECTED(1505, 502, "External service rejected the request", false),
    INVALID_PARTNER_RESPONSE(1506, 502, "Invalid response from external service", false);

    private final int code;
    private final int httpStatus;
    private final String description;
    private final boolean retryable;

    public static ErrorCode fromPartnerStatus(int status) {
        return switch (status) {
            case 429 -> RATE_LIMIT_EXCEEDED;
            case 503 -> SERVICE_UNAVAILABLE;
            case 504 -> EXTERNAL_SERVICE_TIMEOUT;
            default -> status >= 500 && status <= 599 ? EXTERNAL_SERVICE_ERROR : PARTNER_REJECTED;
        };
    }
}
