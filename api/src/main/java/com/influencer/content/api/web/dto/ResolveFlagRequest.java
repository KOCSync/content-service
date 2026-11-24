package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ResolveFlagRequest(

        @NotBlank(message = "ruleType không được để trống")
        @Pattern(regexp = "MANDATORY_HASHTAG|BRAND_TAG|PROMO_LINK|DISCOUNT_CODE|PUBLISH_DEADLINE|MISSING_REQUIRED_ELEMENT|DUPLICATE_CONTENT|INAPPROPRIATE_CONTENT|UNAUTHORIZED_AI_CONTENT",
                message = "ruleType không hợp lệ")
        String ruleType,

        @NotBlank(message = "resolution không được để trống")
        @Pattern(regexp = "UPHELD|OVERRULED", message = "resolution phải là UPHELD hoặc OVERRULED")
        String resolution,

        @NotBlank(message = "reason không được để trống")
        @Size(max = 2000, message = "reason tối đa 2000 ký tự")
        String reason) {
}