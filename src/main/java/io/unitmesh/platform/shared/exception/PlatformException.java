package io.unitmesh.platform.shared.exception;

import java.util.Map;

public class PlatformException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Map<String, Object> details;

    public PlatformException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public PlatformException(ErrorCode errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}
