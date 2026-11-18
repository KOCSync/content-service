package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** BIZ-12 — business tạo phiên bản điều khoản campaign. */
public record CreateTermRequest(
        @NotBlank(message = "termsVersion không được để trống")
        String termsVersion,
        String termsContent,
        @Min(value = 1, message = "requiredPosts phải >= 1")
        int requiredPosts,
        @Min(value = 1, message = "campaignDurationDays phải >= 1")
        int campaignDurationDays) {

    /** Legacy — requiredPosts=1, duration=7 */
    public CreateTermRequest(String termsVersion, String termsContent) {
        this(termsVersion, termsContent, 1, 7);
    }
}