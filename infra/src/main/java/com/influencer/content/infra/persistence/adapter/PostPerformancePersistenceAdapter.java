package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.PostPerformanceRepositoryPort;
import com.influencer.content.core.domain.model.PostPerformanceSnapshot;
import com.influencer.content.infra.persistence.entity.PostPerformanceSnapshotJpaEntity;
import com.influencer.content.infra.persistence.repository.PostPerformanceSnapshotJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Component
public class PostPerformancePersistenceAdapter implements PostPerformanceRepositoryPort {

    private final PostPerformanceSnapshotJpaRepository jpaRepository;

    public PostPerformancePersistenceAdapter(PostPerformanceSnapshotJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public void save(PostPerformanceSnapshot snapshot) {
        jpaRepository.save(PostPerformanceSnapshotJpaEntity.from(snapshot));
    }

    @Override
    public List<PostPerformanceSnapshot> findByPostId(UUID postId) {
        return jpaRepository.findByPostIdOrderByCheckedAtDesc(postId).stream()
                .map(PostPerformancePersistenceAdapter::toDomain)
                .toList();
    }
    @Override
    public List<PostPerformanceSnapshot> findDailyBaseline(UUID kocId,
            com.influencer.content.core.domain.model.PlatformType platform, UUID excludedPostId,
            java.time.Instant publishedBefore) {
        return jpaRepository.findLatestDailySnapshotsByDistinctPost(kocId, platform.name(),
                        excludedPostId, publishedBefore)
                .stream().map(PostPerformancePersistenceAdapter::toDomain).toList();
    }
    @Override public List<PostPerformanceSnapshot> findByCampaignId(UUID campaignId){return jpaRepository
            .findByCampaignIdOrderByCheckedAtDesc(campaignId).stream().map(PostPerformancePersistenceAdapter::toDomain).toList();}

    private static PostPerformanceSnapshot toDomain(PostPerformanceSnapshotJpaEntity e) {
        return PostPerformanceSnapshot.restore(e.getId(), e.getPostId(), e.getKocId(),
                e.getCampaignId(), e.getViewCount(), e.getLikeCount(), e.getCommentCount(),
                e.getShareCount(), e.getEngagementRate(), e.isPassed(),e.getSnapshotType(),e.getLikeRate(),
                e.getCommentRate(),e.getShareRate(),e.getAnomalyStatus(),e.getAnomalyReasons(),
                e.getCheckedAt().toInstant(java.time.ZoneOffset.UTC));
    }
}
