package com.influencer.content.core.domain.exception;

/** Trạng thái không hợp lệ / xung đột dữ liệu (không đủ tồn kho, sai transition) — 409. */
public class ConflictException extends DomainException {

    public ConflictException(String message) {
        super(message);
    }
}
