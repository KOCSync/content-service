package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** PUT /api/v1/inventories/{id} — cập nhật tổng số lượng (FR-09). */
public record UpdateInventoryRequest(
        @NotNull(message = "totalQuantity không được để trống")
        @Min(value = 0, message = "totalQuantity phải >= 0")
        Integer totalQuantity) {
}
