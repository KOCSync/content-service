package com.influencer.content.core.domain.exception;

/** Không tìm thấy bài đăng — 404. */
public class PostNotFoundException extends DomainException {

    public PostNotFoundException(String message) {
        super(message);
    }
}
