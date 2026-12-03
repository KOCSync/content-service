package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.PostRepositoryPort;
import com.influencer.content.core.domain.model.PublishedPost;
import com.influencer.content.core.domain.model.PublishedPostMetrics;
import com.influencer.content.infra.persistence.entity.PublishedPostEntity;
import com.influencer.content.infra.persistence.repository.PostPerformanceSnapshotJpaRepository;
import com.influencer.content.infra.persistence.repository.PostSnapshotStatsProjection;
import com.influencer.content.infra.persistence.repository.PublishedPostJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho bài đăng MXH (published_posts). */
@Component
@Transactional(readOnly = true)
public class PublishedPostPersistenceAdapter implements PostRepositoryPort {

    private final PublishedPostJpaRepository jpaRepository;
    private final PostPerformanceSnapshotJpaRepository snapshotJpaRepository;

    public PublishedPostPersistenceAdapter(PublishedPostJpaRepository jpaRepository,
                                           PostPerformanceSnapshotJpaRepository snapshotJpaRepository) {
        this.jpaRepository = jpaRepository;
        this.snapshotJpaRepository = snapshotJpaRepository;
    }

    @Override
    @Transactional
    public PublishedPost save(PublishedPost post) {
        PublishedPostEntity entity = jpaRepository.findById(post.getId())
                .map(existing -> {
                    existing.apply(post);
                    return existing;
                })
                .orElseGet(() -> PublishedPostEntity.from(post));
        return jpaRepository.save(entity).toDomain();
    }

    @Override
    public Optional<PublishedPost> findById(UUID id) {
        return jpaRepository.findById(id).map(PublishedPostEntity::toDomain);
    }

    @Override
    public Optional<PublishedPost> findByIdForUpdate(UUID id) {
        return jpaRepository.findByIdForUpdate(id).map(PublishedPostEntity::toDomain);
    }

    @Override
    public Optional<PublishedPost> findByDraftId(UUID draftId) {
        return jpaRepository.findFirstByDraftIdOrderByIdAsc(draftId).map(PublishedPostEntity::toDomain);
    }

    @Override
    public Optional<PublishedPost> findByDraftIdAndPlatform(UUID draftId, com.influencer.content.core.domain.model.PlatformType platform) {
        return jpaRepository.findByDraftIdAndPlatform(draftId, platform).map(PublishedPostEntity::toDomain);
    }

    @Override
    public List<PublishedPost> findByCampaignId(UUID campaignId) {
        return jpaRepository.findByCampaignId(campaignId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    /** SEC-1 — lọc tenant ở SQL. */
    @Override
    public List<PublishedPost> findByBusinessId(UUID businessId) {
        return jpaRepository.findByBusinessId(businessId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    @Override
    public List<PublishedPost> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
        return jpaRepository.findByBusinessIdAndCampaignId(businessId, campaignId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    @Override
    public List<PublishedPost> findByKocId(UUID kocId) {
        return jpaRepository.findByKocId(kocId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    /** F15 — batch query task view */
    @Override
    public List<PublishedPost> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.findByCampaignIdAndKocId(campaignId, kocId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    /** BIZ-5 — chống 1 URL 2 post. */
    @Override
    public boolean existsByPlatformAndPostUrlAndIdNot(
            com.influencer.content.core.domain.model.PlatformType platform, String postUrl, UUID id) {
        return jpaRepository.existsByPlatformAndPostUrlAndIdNot(platform, postUrl, id);
    }

    @Override
    public boolean existsByPlatformAndExternalPostIdAndIdNot(
            com.influencer.content.core.domain.model.PlatformType platform,
            String externalPostId, UUID id) {
        return jpaRepository.existsByPlatformAndExternalPostIdAndIdNot(platform, externalPostId, id);
    }

    @Override
    public List<PublishedPost> findAll() {
        return jpaRepository.findAll().stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    /**
     * Bảng "Bài đã đăng" cho Business: đọc thẳng latest_* trên published_posts (1 query),
     * kèm 1 query phụ thống kê snapshot theo post (số lượng + anomaly gần nhất).
     */
    @Override
    public List<PublishedPostMetrics> findByCampaignIdWithMetrics(UUID campaignId) {
        List<PublishedPostEntity> posts =
                jpaRepository.findByCampaignIdOrderByPublishedAtDesc(campaignId);
        if (posts.isEmpty()) {
            return List.of();
        }
        Map<UUID, PostSnapshotStatsProjection> stats = new HashMap<>();
        for (PostSnapshotStatsProjection row :
                snapshotJpaRepository.findSnapshotStatsByCampaignId(campaignId)) {
            stats.put(row.getPostId(), row);
        }
        return posts.stream().map(entity -> {
            PostSnapshotStatsProjection row = stats.get(entity.getId());
            long count = row == null ? 0L : row.getSnapshotCount();
            String anomaly = row == null ? null : row.getLatestAnomaly();
            return new PublishedPostMetrics(entity.toDomain(), count, anomaly, null, null);
        }).toList();
    }

    @Override
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public List<PublishedPost> findCandidatesForReverify(UUID lastId, int limit) {
        return verificationCandidates(lastId, limit);
    }

    @Override
    @Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW)
    public List<PublishedPost> findCandidatesForDailyPerformance(UUID lastId, int limit) {
        return verificationCandidates(lastId, limit);
    }

    @Override
    public List<PublishedPost> findPayoutCandidates(UUID campaignId, UUID kocId) {
        return jpaRepository.findPayoutCandidates(campaignId, kocId).stream()
                .map(PublishedPostEntity::toDomain)
                .toList();
    }

    private List<PublishedPost> verificationCandidates(UUID lastId, int limit) {
        List<PublishedPostEntity> page = lastId == null
                ? jpaRepository.findFirstVerificationCandidates(limit)
                : jpaRepository.findVerificationCandidatesAfter(lastId, limit);
        return page.stream().map(PublishedPostEntity::toDomain).toList();
    }
}
