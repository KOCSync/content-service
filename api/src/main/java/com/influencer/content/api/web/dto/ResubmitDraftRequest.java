package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/v1/content-drafts/{id}/resubmit - media mới bắt buộc. */
public record ResubmitDraftRequest(
        @NotBlank(message = "mediaUrl không được để trống")
        @Size(max = 500, message = "mediaUrl tối đa 500 ký tự")
        String mediaUrl) {
}
