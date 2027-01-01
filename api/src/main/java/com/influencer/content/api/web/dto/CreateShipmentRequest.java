package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/**
 * POST /api/v1/sample-shipments — tạo yêu cầu vận chuyển sản phẩm mẫu (FR-09).
 * A5: requiredPosts mặc định 1, campaignDurationDays mặc định 7 (không truyền).
 */
public record CreateShipmentRequest(
        @NotNull(message = "campaignId không được để trống")
        UUID campaignId,

        @NotNull(message = "kocId không được để trống")
        UUID kocId,

        @NotBlank(message = "productName không được để trống")
        @Size(max = 255, message = "productName tối đa 255 ký tự")
        String productName,

        @Min(value = 1, message = "requiredPosts phải >= 1")
        @Max(value = 100, message = "requiredPosts tối đa 100")
        Integer requiredPosts,

        @Min(value = 1, message = "campaignDurationDays phải >= 1")
        @Max(value = 365, message = "campaignDurationDays tối đa 365")
        Integer campaignDurationDays,

        /** BIZ-5 — link sản phẩm TikTok Shop để KOC gắn vào bài (optional). */
        @Size(max = 500, message = "productUrl tối đa 500 ký tự")
        @Pattern(regexp = "(?i)(|https?://[^\\s/?#]+[^\\s]*)", message = "productUrl phải là URL http/https")
        String productUrl) {
}
