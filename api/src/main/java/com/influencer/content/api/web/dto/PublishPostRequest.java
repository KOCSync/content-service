package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** POST /api/v1/published-posts — KOC đăng bài từ draft APPROVED (BR-4.1), không postUrl (chờ compliance check). */
public record PublishPostRequest(
        @NotNull(message = "draftId không được để trống")
        UUID draftId,

        @NotBlank(message = "platform không được để trống")
        @Pattern(regexp = "TIKTOK|FACEBOOK|YOUTUBE",
                message = "platform phải là TIKTOK, FACEBOOK hoặc YOUTUBE")
        String platform) {
}