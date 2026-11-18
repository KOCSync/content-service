package com.influencer.content.api.web.dto;

import com.influencer.content.core.domain.model.SampleShipment;

import java.time.Instant;
import java.util.UUID;

/** Response yêu cầu vận chuyển — status pending/shipped/delivered (FR-09). */
public record ShipmentResponse(
        UUID id,
        UUID campaignId,
        UUID kocId,
        String productName,
        String productUrl,
        String trackingNo,
        String status,
        Instant shippedAt,
        Instant receivedAt,
        Instant createdAt) {

    public static ShipmentResponse from(SampleShipment shipment) {
        return new ShipmentResponse(
                shipment.getId(),
                shipment.getCampaignId(),
                shipment.getKocId(),
                shipment.getProductName(),
                shipment.getProductUrl(),
                shipment.getTrackingNo(),
                shipment.getStatus().name(),
                shipment.getShippedAt(),
                shipment.getReceivedAt(),
                shipment.getCreatedAt());
    }
}
