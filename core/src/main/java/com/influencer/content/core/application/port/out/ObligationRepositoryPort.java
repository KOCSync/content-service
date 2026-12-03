package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PublishingObligation;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound port cho nghĩa vụ đăng bài A5 (publishing_obligations). */
public interface ObligationRepositoryPort {

    PublishingObligation save(PublishingObligation obligation);

    Optional<PublishingObligation> findById(UUID id);

    /** Serialize counter changes and legacy-credit recovery inside a write transaction. */
    default Optional<PublishingObligation> findByIdForUpdate(UUID id) { return findById(id); }

    Optional<PublishingObligation> findByShipmentId(UUID shipmentId);

    /** Migration 026: UNIQUE (campaignId, kocId) — hỗ trợ task view + guard. */
    Optional<PublishingObligation> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    List<PublishingObligation> findByCampaignId(UUID campaignId);

    List<PublishingObligation> findByKocId(UUID kocId);

    /** Scheduler — OPEN quá deadline để chuyển BREACHED. */
    List<PublishingObligation> findOverdue(Instant now);
}
