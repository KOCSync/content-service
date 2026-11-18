package com.influencer.content.core.domain.exception;

/** Không tìm thấy tồn kho sản phẩm mẫu — 404. */
public class InventoryNotFoundException extends DomainException {

    public InventoryNotFoundException(String message) {
        super(message);
    }
}
