package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/v1/published-posts/{id}/confirm-publish — KOC báo đã đăng bài lên MXH thật. */
public record ConfirmPublishRequest(
        @NotBlank(message = "postUrl không được để trống")
        @Size(max = 500, message = "postUrl tối đa 500 ký tự")
        String postUrl) {
}