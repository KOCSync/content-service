package com.influencer.content.core.domain.model;

/**
 * Lỗi tạm thời khi xác minh bài MXH (R9) — KHÔNG đổi trạng thái post,
 * chỉ cập nhật lastVerifiedAt + audit. KOC/không ai cần sửa gì:
 * lần xác minh sau có thể thành công. Lý do chỉ ghi trong audit log
 * (ContentAuditEventType.POST_VERIFICATION_UNAVAILABLE / DAILY_SNAPSHOT_UNAVAILABLE),
 * không persist vào published_posts.verification_failure_reason.
 * Header handler: VerificationTemporarilyUnavailableException → SYS_002.
 */
public enum TransientFailureReason {
    /** API MXH timeout / 5xx. */
    API_UNAVAILABLE,
    /** Platform catalog (capability) không phản hồi. */
    CATALOG_UNAVAILABLE,
    /** Vuớt rate limit gọi API MXH. */
    RATE_LIMITED
}
