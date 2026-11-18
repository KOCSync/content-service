package com.influencer.content.core.domain.model;

/**
 * Lỗi xác định (vĩnh viễn) khi xác minh bài MXH — VERIFIED → INVALID,
 * persisted vào cột verification_failure_reason (CHECK constraint changeset 018/025).
 * Khác {@link TransientFailureReason}: lỗi tạm thời không đổi trạng thái.
 */
public enum PermanentFailureReason {
    URL_NOT_PARSEABLE,
    POST_NOT_FOUND,
    NOT_OWNED,
    ACCOUNT_UNLINKED,
    UNSUPPORTED_PLATFORM,
    DUPLICATE_EXTERNAL_POST,
    /** Bài còn tồn tại nhưng không nhắc từ khoá campaign — final-verify fail (BR-4.3). */
    KEYWORD_MISMATCH
}
