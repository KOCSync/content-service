package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** POST /api/v1/inventories — nhập tồn kho sản phẩm mẫu cho campaign (FR-09). */
public record CreateInventoryRequest(
        @NotNull(message = "campaignId không được để trống")
        UUID campaignId,

        @NotBlank(message = "productName không được để trống")
        @Size(max = 255, message = "productName tối đa 255 ký tự")
        String productName,

        @NotNull(message = "totalQuantity không được để trống")
        @Min(value = 0, message = "totalQuantity phải >= 0")
        Integer totalQuantity) {
}
