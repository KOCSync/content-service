package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.NotBlank;

/** Request xác nhận presigned upload — objectPath nhận từ bước upload-url. */
public record DraftVideoCompleteRequest(
        @NotBlank(message = "objectPath bắt buộc")
        String objectPath) {
}
