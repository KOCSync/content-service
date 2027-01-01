package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** BIZ-12 — business tạo phiên bản điều khoản campaign. */
public record CreateTermRequest(
        @NotBlank(message = "termsVersion không được để trống")
        @Size(max = 20, message = "termsVersion tối đa 20 ký tự")
        String termsVersion,
        String termsContent,
        @Min(value = 1, message = "requiredPosts phải >= 1")
        @Max(value = 100, message = "requiredPosts tối đa 100")
        int requiredPosts,
        @Min(value = 1, message = "campaignDurationDays phải >= 1")
        @Max(value = 365, message = "campaignDurationDays tối đa 365")
        int campaignDurationDays) {

    /** Legacy — requiredPosts=1, duration=7 */
    public CreateTermRequest(String termsVersion, String termsContent) {
        this(termsVersion, termsContent, 1, 7);
    }
}