package com.influencer.content.core.domain.exception;

/** Không tìm thấy yêu cầu vận chuyển — 404. */
public class ShipmentNotFoundException extends DomainException {

    public ShipmentNotFoundException(String message) {
        super(message);
    }
}
