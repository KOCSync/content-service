package com.influencer.content.api.web.error;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Body lỗi thống nhất (giống contract các service khác):
 * {timestamp, code, status, error, message[, errors]}.
 */
public record ErrorResponse(
        LocalDateTime timestamp,
        String code,
        int status,
        String error,
        String message,
        Map<String, String> errors) {

    /** Không có field validate. */
    public static ErrorResponse of(LocalDateTime timestamp, ErrorCode errorCode, String message) {
        return new ErrorResponse(timestamp, errorCode.getCode(), errorCode.getStatus().value(),
                errorCode.getError(), message, null);
    }

    /** Kèm map lỗi field (REQ_001). */
    public static ErrorResponse of(LocalDateTime timestamp, ErrorCode errorCode, String message,
                                   Map<String, String> errors) {
        return new ErrorResponse(timestamp, errorCode.getCode(), errorCode.getStatus().value(),
                errorCode.getError(), message, errors);
    }
}
