package com.influencer.content.api.web.dto;

import jakarta.validation.constraints.Size;

/** PUT /api/v1/sample-shipments/{id}/ship — đánh dấu đã gửi (kèm trackingNo nếu có). */
public record ShipShipmentRequest(
        @Size(max = 255, message = "trackingNo tối đa 255 ký tự")
        String trackingNo) {
}
