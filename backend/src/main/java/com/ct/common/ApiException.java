package com.ct.common;

/**
 * A business error with a known {@link ErrorCode}. Throw it from services; {@link GlobalExceptionHandler}
 * turns it into the matching HTTP response.
 *
 * <pre>{@code throw new ApiException(ErrorCode.PROJECT_NOT_FOUND);}</pre>
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;

    public ApiException(ErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
