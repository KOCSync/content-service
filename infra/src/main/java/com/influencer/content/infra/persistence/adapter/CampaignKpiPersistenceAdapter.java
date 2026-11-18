package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.KpiRepositoryPort;
import com.influencer.content.core.domain.model.CampaignKpiSnapshot;
import com.influencer.content.infra.persistence.entity.CampaignKpiSnapshotJpaEntity;
import com.influencer.content.infra.persistence.repository.CampaignKpiSnapshotJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Component
public class CampaignKpiPersistenceAdapter implements KpiRepositoryPort {

    private final CampaignKpiSnapshotJpaRepository repo;

    public CampaignKpiPersistenceAdapter(CampaignKpiSnapshotJpaRepository repo) {
        this.repo = repo;
    }

    @Override
    @Transactional
    public void save(CampaignKpiSnapshot snapshot) {
        repo.save(CampaignKpiSnapshotJpaEntity.from(snapshot));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<CampaignKpiSnapshot> findLatestByCampaignId(UUID campaignId, UUID businessId) {
        return repo.findFirstByCampaignIdAndBusinessIdOrderByCapturedAtDesc(campaignId, businessId)
                .map(CampaignKpiSnapshotJpaEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Instant> findLastRefreshTime(UUID campaignId, UUID businessId) {
        return repo.findFirstByCampaignIdAndBusinessIdOrderByCapturedAtDesc(campaignId, businessId)
                .map(e -> e.getCapturedAt().toInstant(java.time.ZoneOffset.UTC));
    }
}