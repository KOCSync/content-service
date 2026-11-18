package com.influencer.content.core.domain.exception;

/** Không tìm thấy bản nháp nội dung — 404. */
public class DraftNotFoundException extends DomainException {

    public DraftNotFoundException(String message) {
        super(message);
    }
}
