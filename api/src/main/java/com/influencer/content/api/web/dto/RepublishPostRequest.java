package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /api/v1/published-posts/{id}/republish — KOC đăng lại post INVALID (BR-4.3). */
public record RepublishPostRequest(
        @NotBlank(message = "postUrl không được để trống")
        @Size(max = 500, message = "postUrl tối đa 500 ký tự")
        String postUrl) {
}
