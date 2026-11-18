package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.SampleShipment;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShipmentRepositoryPort {

    SampleShipment save(SampleShipment shipment);

    Optional<SampleShipment> findById(UUID id);

    List<SampleShipment> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc theo tenant ngay ở SQL (thay findAll + lọc trong RAM). */
    List<SampleShipment> findByBusinessId(UUID businessId);

    List<SampleShipment> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    List<SampleShipment> findAll();

    /** KOC xem lô hàng của mình (GET /sample-shipments/mine). */
    List<SampleShipment> findByKocId(UUID kocId);

    void deleteById(UUID id);

    /** Gate BR-3.2 — KOC có lô hàng nào cho campaign này chưa? */
    boolean existsByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    /** Gate BR-3.2 — KOC đã xác nhận nhận hàng (DELIVERED) cho campaign này chưa? */
    boolean existsDeliveredByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    /** Suy businessId (tenant) cho draft từ lô hàng của campaign + KOC. */
    Optional<SampleShipment> findFirstByCampaignIdAndKocId(UUID campaignId, UUID kocId);
}
