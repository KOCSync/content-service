package com.influencer.content.api.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * POST /api/v1/published-posts/{id}/compliance-checks — mô phỏng AI compliance
 * (BR-4.2/BR-4.4): client gửi danh sách kết quả từng rule; hệ thống ghi và
 * chuyển post VERIFIED (đủ PASS) hoặc INVALID (có FAIL — BR-4.3).
 */
public record RunComplianceCheckRequest(
        @NotEmpty(message = "checks không được để trống")
        List<@Valid @NotNull(message = "checks không được chứa phần tử null") CheckItem> checks) {

    public record CheckItem(
            @NotBlank(message = "ruleType không được để trống")
            @Pattern(regexp = "MANDATORY_HASHTAG|BRAND_TAG|PROMO_LINK|DISCOUNT_CODE|PUBLISH_DEADLINE|MISSING_REQUIRED_ELEMENT|DUPLICATE_CONTENT|INAPPROPRIATE_CONTENT|UNAUTHORIZED_AI_CONTENT",
                    message = "ruleType không hợp lệ")
            String ruleType,

            @NotBlank(message = "result không được để trống")
            @Pattern(regexp = "PASS|FAIL", message = "result phải là PASS hoặc FAIL")
            String result,

            @Size(max = 2000, message = "flagReason tối đa 2000 ký tự")
            String flagReason) {
    }
}
