package com.influencer.content.core.domain.exception;

/**
 * R9 (multi-platform) — KOC chưa link / unlink platform social khi có bài chưa
 * final-verify. PostService đánh FAIL, không bỏ qua.
 */
public class SocialVerificationUnavailableException extends DomainException {

    public SocialVerificationUnavailableException(String reason) {
        super(reason);
    }
}
