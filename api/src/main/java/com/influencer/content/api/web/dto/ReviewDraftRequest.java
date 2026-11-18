package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * PUT /api/v1/content-drafts/{id}/review — Business duyệt / yêu cầu chỉnh sửa.
 * BR-3.3 — comment bắt buộc khi revision_requested (kiểm tra thêm ở domain).
 */
public record ReviewDraftRequest(
        @NotBlank(message = "decision không được để trống")
        @Pattern(regexp = "APPROVED|REVISION_REQUESTED",
                message = "decision phải là APPROVED hoặc REVISION_REQUESTED")
        String decision,

        @Size(max = 2000, message = "comment tối đa 2000 ký tự")
        String comment) {
}
