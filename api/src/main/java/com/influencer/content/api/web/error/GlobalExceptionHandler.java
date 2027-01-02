package com.influencer.content.api.web.error;

import com.influencer.content.core.domain.exception.BadRequestException;
import com.influencer.content.core.domain.exception.CampaignClosedException;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.exception.DraftNotFoundException;
import com.influencer.content.core.domain.exception.InventoryNotFoundException;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.PostNotFoundException;
import com.influencer.content.core.domain.exception.OwnershipVerificationException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.exception.ShipmentNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ánh xạ exception -> body lỗi thống nhất:
 * {timestamp, code, status, error, message[, errors]} + enum ErrorCode.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Map<Class<?>, ErrorCode> STATUS_BY_EXCEPTION = new LinkedHashMap<>();

    static {
        STATUS_BY_EXCEPTION.put(InventoryNotFoundException.class, ErrorCode.CNT_001);
        STATUS_BY_EXCEPTION.put(ShipmentNotFoundException.class, ErrorCode.CNT_001);
        STATUS_BY_EXCEPTION.put(DraftNotFoundException.class, ErrorCode.CNT_001);
        STATUS_BY_EXCEPTION.put(PostNotFoundException.class, ErrorCode.CNT_001);
        STATUS_BY_EXCEPTION.put(OperationNotPermittedException.class, ErrorCode.CNT_002);
        STATUS_BY_EXCEPTION.put(ConflictException.class, ErrorCode.CNT_003);
        STATUS_BY_EXCEPTION.put(BadRequestException.class, ErrorCode.REQ_003);
        STATUS_BY_EXCEPTION.put(OwnershipVerificationException.class, ErrorCode.CNT_004);
        STATUS_BY_EXCEPTION.put(CampaignClosedException.class, ErrorCode.CNT_005);
        STATUS_BY_EXCEPTION.put(VerificationTemporarilyUnavailableException.class, ErrorCode.SYS_002);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ErrorCode errorCode = ErrorCode.REQ_001;
        return build(errorCode, "Validation failed", errors);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            MissingRequestHeaderException.class,
            MethodArgumentTypeMismatchException.class,
            MultipartException.class})
    public ResponseEntity<ErrorResponse> handleMalformed(Exception ex, HttpServletRequest request) {
        return build(ErrorCode.REQ_002, "Malformed request: " + request.getRequestURI(), null);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return build(ErrorCode.CNT_002, "Access Denied", null);
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotAllowed(HttpRequestMethodNotSupportedException ex) {
        return build(ErrorCode.REQ_004,
                "Method " + ex.getMethod() + " not supported", null);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleTooLarge(MaxUploadSizeExceededException ex) {
        return build(ErrorCode.REQ_006, "Upload exceeds size limit", null);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(HttpMediaTypeNotSupportedException ex) {
        return build(ErrorCode.REQ_005, "Content-Type " + ex.getContentType() + " not supported", null);
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex) {
        return build(ErrorCode.CNT_001, "Not Found: " + ex.getResourcePath(), null);
    }

    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoHandler(NoHandlerFoundException ex) {
        return build(ErrorCode.CNT_001, "Not Found: " + ex.getRequestURL(), null);
    }

    /** Giữ status + reason + header (vd. Retry-After) của ResponseStatusException thay vì đổi thành 500. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ErrorResponse> handleResponseStatus(ResponseStatusException ex) {
        HttpStatusCode statusCode = ex.getStatusCode();
        HttpStatus resolved = HttpStatus.resolve(statusCode.value());
        String error = resolved != null ? resolved.getReasonPhrase() : String.valueOf(statusCode.value());
        String message = ex.getReason() != null ? ex.getReason() : error;
        if (statusCode.is5xxServerError()) {
            log.warn("ResponseStatusException {}: {}", statusCode.value(), message);
        }
        ErrorResponse body = new ErrorResponse(LocalDateTime.now(), codeForStatus(statusCode),
                statusCode.value(), error, message, null);
        return ResponseEntity.status(statusCode).headers(ex.getHeaders()).body(body);
    }

    private static String codeForStatus(HttpStatusCode status) {
        for (ErrorCode code : ErrorCode.values()) {
            if (code.getStatus().value() == status.value() && code != ErrorCode.REQ_001
                    && code != ErrorCode.REQ_003) {
                return code.getCode();
            }
        }
        return status.is4xxClientError() ? ErrorCode.REQ_002.getCode() : ErrorCode.SYS_001.getCode();
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApi(ApiException ex) {
        return build(ex.getErrorCode(), ex.getMessage(), null);
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<ErrorResponse> handleAny(Throwable ex, HttpServletRequest request) {
        ErrorCode errorCode = STATUS_BY_EXCEPTION.entrySet().stream()
                .filter(entry -> entry.getKey().isAssignableFrom(ex.getClass()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(null);

        if (errorCode != null) {
            return build(errorCode, ex.getMessage(), null);
        }

        log.error("Unhandled exception on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(ErrorCode.SYS_001, "Internal server error", null);
    }

    private ResponseEntity<ErrorResponse> build(ErrorCode errorCode, String message,
                                                Map<String, String> errors) {
        ErrorResponse body = errors == null
                ? ErrorResponse.of(LocalDateTime.now(), errorCode, message)
                : ErrorResponse.of(LocalDateTime.now(), errorCode, message, errors);
        return ResponseEntity.status(HttpStatus.valueOf(errorCode.getStatus().value())).body(body);
    }
}
