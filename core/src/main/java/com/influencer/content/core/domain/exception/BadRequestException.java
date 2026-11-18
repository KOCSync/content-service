package com.influencer.content.core.domain.exception;

/** Request sai hợp lệ (ngữ nghiệp bị vi phạm ở mức 400). */
public class BadRequestException extends DomainException {

    public BadRequestException(String message) {
        super(message);
    }
}
