package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** POST /api/v1/content-drafts — KOC nộp bản nháp (gate BR-3.2). */
public record SubmitDraftRequest(
        @NotNull(message = "campaignId không được để trống")
        UUID campaignId,

        /** task_id — cross-service ref → campaign-service.tasks.id (nullable, service chưa có). */
        UUID taskId,

        @NotBlank(message = "mediaUrl không được để trống")
        @Size(max = 500, message = "mediaUrl tối đa 500 ký tự")
        String mediaUrl) {
}
