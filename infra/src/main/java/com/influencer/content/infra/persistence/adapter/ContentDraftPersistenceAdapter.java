package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.DraftRepositoryPort;
import com.influencer.content.core.domain.model.ContentDraft;
import com.influencer.content.core.domain.model.DraftStatus;
import com.influencer.content.infra.persistence.entity.ContentDraftEntity;
import com.influencer.content.infra.persistence.repository.ContentDraftJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Adapter JPA cho bản nháp nội dung (content_drafts). */
@Component
@Transactional(readOnly = true)
public class ContentDraftPersistenceAdapter implements DraftRepositoryPort {

    private final ContentDraftJpaRepository jpaRepository;

    public ContentDraftPersistenceAdapter(ContentDraftJpaRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    @Transactional
    public ContentDraft save(ContentDraft draft) {
        ContentDraftEntity entity = jpaRepository.findById(draft.getId())
                .map(existing -> {
                    existing.apply(draft);
                    return existing;
                })
                .orElseGet(() -> ContentDraftEntity.from(draft));
        return jpaRepository.save(entity).toDomain();
    }

    @Override
    public Optional<ContentDraft> findById(UUID id) {
        return jpaRepository.findById(id).map(ContentDraftEntity::toDomain);
    }

    @Override
    public List<ContentDraft> findByCampaignIdAndKocId(UUID campaignId, UUID kocId) {
        return jpaRepository.findByCampaignIdAndKocIdOrderByVersionDesc(campaignId, kocId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public List<ContentDraft> findByCampaignId(UUID campaignId) {
        return jpaRepository.findByCampaignId(campaignId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    /** SEC-1 — lọc tenant ở SQL. */
    @Override
    public List<ContentDraft> findByBusinessId(UUID businessId) {
        return jpaRepository.findByBusinessId(businessId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public List<ContentDraft> findByBusinessIdAndCampaignId(UUID businessId, UUID campaignId) {
        return jpaRepository.findByBusinessIdAndCampaignId(businessId, campaignId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public boolean hasUnownedDrafts(UUID campaignId) {
        return jpaRepository.existsByCampaignIdAndBusinessIdIsNull(campaignId);
    }

    @Override
    @Transactional
    public void assignUnownedDrafts(UUID campaignId, UUID verifiedBusinessId) {
        jpaRepository.assignUnownedDrafts(campaignId, verifiedBusinessId);
    }

    @Override
    public List<ContentDraft> findByKocId(UUID kocId) {
        return jpaRepository.findByKocId(kocId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public List<ContentDraft> findByTaskId(UUID taskId) {
        return jpaRepository.findByTaskId(taskId).stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public List<ContentDraft> findAll() {
        return jpaRepository.findAll().stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public int findMaxVersion(UUID campaignId, UUID kocId) {
        ContentDraftEntity top =
                jpaRepository.findTopByCampaignIdAndKocIdOrderByVersionDesc(campaignId, kocId);
        return top == null ? 0 : top.toDomain().getVersion();
    }

    @Override
    public boolean existsSubmitted(UUID campaignId, UUID kocId) {
        return jpaRepository.existsByCampaignIdAndKocIdAndStatus(campaignId, kocId,
                DraftStatus.SUBMITTED);
    }

    @Override
    public boolean existsByTaskId(UUID taskId) {
        return taskId != null && jpaRepository.existsByTaskId(taskId);
    }

    @Override
    public boolean existsSubmittedByTaskId(UUID taskId) {
        return jpaRepository.existsByTaskIdAndStatus(taskId, DraftStatus.SUBMITTED);
    }

    @Override
    public boolean existsByPreviousDraftId(UUID previousDraftId) {
        return jpaRepository.existsByPreviousDraftId(previousDraftId);
    }

    @Override
    public List<ContentDraft> findDueVideos(java.time.Instant now, UUID lastId, int limit) {
        return jpaRepository.findDueVideos(LocalDateTime.ofInstant(now, ZoneOffset.UTC), lastId, limit)
                .stream()
                .map(ContentDraftEntity::toDomain)
                .toList();
    }

    @Override
    public List<ContentDraft> findByUploadFileId(UUID fileId) {
        return jpaRepository.findByUploadFileId(fileId).stream().map(ContentDraftEntity::toDomain).toList();
    }

    @Override
    @Transactional
    public int markVideoDeleted(java.util.Collection<UUID> draftIds, java.time.Instant at) {
        if (draftIds.isEmpty()) {
            return 0;
        }
        return jpaRepository.markVideoDeleted(draftIds, LocalDateTime.ofInstant(at, ZoneOffset.UTC));
    }

    @Override
    public List<ContentDraft> findVideosByCampaignId(UUID campaignId) {
        return jpaRepository.findRetainedFilesByCampaignId(campaignId).stream()
                .map(ContentDraftEntity::toDomain).toList();
    }

    @Override
    public List<ContentDraft> findVideosByKocId(UUID kocId) {
        return jpaRepository.findRetainedFilesByKocId(kocId).stream()
                .map(ContentDraftEntity::toDomain).toList();
    }
}
