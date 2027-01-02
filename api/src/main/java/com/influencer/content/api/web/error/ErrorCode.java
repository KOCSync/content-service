package com.influencer.content.api.web.error;

import org.springframework.http.HttpStatus;

/** Mã lỗi HTTP của content-service (FR-09/FR-10). */
public enum ErrorCode {

    CNT_001("CNT_001", HttpStatus.NOT_FOUND, "Not Found"),
    CNT_002("CNT_002", HttpStatus.FORBIDDEN, "Forbidden"),
    CNT_003("CNT_003", HttpStatus.CONFLICT, "Conflict"),
    REQ_001("REQ_001", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_002("REQ_002", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_003("REQ_003", HttpStatus.BAD_REQUEST, "Bad Request"),
    REQ_004("REQ_004", HttpStatus.METHOD_NOT_ALLOWED, "Method Not Allowed"),
    REQ_005("REQ_005", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported Media Type"),
    REQ_006("REQ_006", HttpStatus.PAYLOAD_TOO_LARGE, "Payload Too Large"),
    CNT_004("CNT_004", HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity"),
    /** Campaign đã dừng (CANCELLED) / kết thúc (COMPLETED) — không nhận nộp bài, duyệt bài. */
    CNT_005("CNT_005", HttpStatus.UNPROCESSABLE_ENTITY, "Unprocessable Entity"),
    SYS_002("SYS_002", HttpStatus.SERVICE_UNAVAILABLE, "Service Unavailable"),
    SYS_001("SYS_001", HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error");

    private final String code;
    private final HttpStatus status;
    private final String error;

    ErrorCode(String code, HttpStatus status, String error) {
        this.code = code;
        this.status = status;
        this.error = error;
    }

    public String getCode() {
        return code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getError() {
        return error;
    }
}
