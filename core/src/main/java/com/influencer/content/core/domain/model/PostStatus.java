package com.influencer.content.core.domain.model;

/**
 * ERD enum {@code post_status}: pending_check → verified / invalid (BR-4.3).
 * INVALID = không đạt compliance, trả về KOC chỉnh sửa.
 */
public enum PostStatus {
    PENDING_CHECK,
    VERIFIED,
    INVALID
}
