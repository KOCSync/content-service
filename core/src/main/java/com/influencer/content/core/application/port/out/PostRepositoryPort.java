package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PlatformType;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishedPostMetrics;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PostRepositoryPort {

    PublishedPost save(PublishedPost post);

    Optional<PublishedPost> findById(UUID id);

    /** Serialize confirmation retries; caller must hold a write transaction. */
    default Optional<PublishedPost> findByIdForUpdate(UUID id) { return findById(id); }

    Optional<PublishedPost> findByDraftId(UUID draftId);
    default Optional<PublishedPost> findByDraftIdAndPlatform(UUID draftId, PlatformType platform) {
        return findByDraftId(draftId).filter(post -> post.getPlatform() == platform);
    }

    List<PublishedPost> findByCampaignId(UUID campaignId);

    /** SEC-1 — lọc theo tenant ngay ở SQL (thay findAll + lọc trong RAM). */
    List<PublishedPost> findByBusinessId(UUID businessId);

    List<PublishedPost> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId);

    /** KOC xem post của chính mình (GET /published-posts không kèm campaign). */
    List<PublishedPost> findByKocId(UUID kocId);

    /** Task view (F15) — batch query post theo lô (campaignId, kocId) tránh N+1. */
    List<PublishedPost> findByCampaignIdAndKocId(UUID campaignId, UUID kocId);

    /**
     * BIZ-5 — chống gian lận: cùng 1 URL MXH không được claim bởi 2 post
     * (đối chiếu với partial unique index UNIQUE(platform, post_url)).
     */
    boolean existsByPlatformAndPostUrlAndIdNot(PlatformType platform, String postUrl, UUID id);

    default boolean existsByPlatformAndExternalPostIdAndIdNot(
            PlatformType platform, String externalPostId, UUID id) {
        return false;
    }

    /** Keyset page for the ownership reverify job; filtering and ordering happen in SQL. */
    default List<PublishedPost> findCandidatesForReverify(UUID lastId, int limit) {
        return List.of();
    }

    /** Keyset page for the daily performance job; filtering and ordering happen in SQL. */
    default List<PublishedPost> findCandidatesForDailyPerformance(UUID lastId, int limit) {
        return List.of();
    }

    /** Posts to verify again immediately before paying a KOC. */
    default List<PublishedPost> findPayoutCandidates(UUID campaignId, UUID kocId) {
        return List.of();
    }

    List<PublishedPost> findAll();

    /**
     * Bảng "Bài đã đăng" cho Business: tất cả post của campaign kèm bản sao số liệu
     * mới nhất (latest_* trên published_posts) + snapshotCount + anomaly của snapshot
     * gần nhất. Sắp xếp published_at DESC. KOC identity để trống — service tự resolve.
     */
    default List<PublishedPostMetrics> findByCampaignIdWithMetrics(UUID campaignId) {
        return List.of();
    }
}
