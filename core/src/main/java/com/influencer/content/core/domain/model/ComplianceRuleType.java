package com.influencer.content.core.domain.model;

/**
 * ERD enum {@code compliance_rule_type} — BR-4.2 (hashtag bắt buộc, brand tag,
 * promo link, discount code, publish deadline) và BR-4.4 (thiếu yếu tố bắt buộc,
 * trùng lặp, nội dung không phù hợp, nội dung AI tạo sinh vi phạm).
 */
public enum ComplianceRuleType {
    MANDATORY_HASHTAG,
    BRAND_TAG,
    PROMO_LINK,
    DISCOUNT_CODE,
    PUBLISH_DEADLINE,
    MISSING_REQUIRED_ELEMENT,
    DUPLICATE_CONTENT,
    INAPPROPRIATE_CONTENT,
    UNAUTHORIZED_AI_CONTENT
}
