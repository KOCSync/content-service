package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.DraftAiReviewRepositoryPort;
import com.influencer.content.core.domain.model.DraftAiReview;
import com.influencer.content.infra.persistence.entity.DraftAiReviewJpaEntity;
import com.influencer.content.infra.persistence.repository.DraftAiReviewJpaRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@Transactional(readOnly = true)
public class DraftAiReviewPersistenceAdapter implements DraftAiReviewRepositoryPort {

    private static final TypeReference<List<DraftAiReview.Criterion>> CRITERIA = new TypeReference<>() {
    };
    private static final TypeReference<List<DraftAiReview.Outcome>> OUTCOMES = new TypeReference<>() {
    };

    private final DraftAiReviewJpaRepository jpa;
    private final ObjectMapper json = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public DraftAiReviewPersistenceAdapter(DraftAiReviewJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional
    public DraftAiReview save(DraftAiReview review) {
        return toDomain(jpa.save(toEntity(review)));
    }

    @Override
    public Optional<DraftAiReview> findLatestByDraftId(UUID draftId) {
        return jpa.findFirstByDraftIdOrderByCreatedAtDescRunNoDesc(draftId).map(this::toDomain);
    }

    @Override
    public long countByDraftId(UUID draftId) {
        return jpa.countByDraftId(draftId);
    }

    @Override
    public long countByDraftIdForFile(UUID draftId, UUID fileId) {
        return jpa.countForFile(draftId, fileId);
    }

    DraftAiReviewJpaEntity toEntity(DraftAiReview r) {
        DraftAiReviewJpaEntity e = new DraftAiReviewJpaEntity();
        e.id = r.getId();
        e.draftId = r.getDraftId();
        e.campaignId = r.getCampaignId();
        e.kocId = r.getKocId();
        e.businessId = r.getBusinessId();
        e.uploadFileId = r.getFileId();
        e.runNo = r.getRunNo();
        e.submissionId = r.getSubmissionId();
        e.jobId = r.getJobId();
        e.status = r.getStatus().name();
        e.verdict = r.getVerdict();
        e.engine = r.getEngine();
        e.summary = r.getSummary();
        e.checklist = write(r.getChecklist());
        e.outcomes = write(r.getOutcomes());
        e.error = r.getError() == null ? null : r.getError().substring(0, Math.min(1000, r.getError().length()));
        e.createdAt = r.getCreatedAt();
        e.createdBy = r.getCreatedBy();
        e.updatedAt = r.getUpdatedAt();
        e.updatedBy = r.getUpdatedBy();
        return e;
    }

    DraftAiReview toDomain(DraftAiReviewJpaEntity e) {
        return DraftAiReview.restore(e.id, e.draftId, e.campaignId, e.kocId, e.businessId, e.uploadFileId,
                e.runNo == null ? 0 : e.runNo, e.submissionId, e.jobId, read(e.checklist, CRITERIA),
                DraftAiReview.Status.valueOf(e.status), e.verdict, e.engine, e.summary, read(e.outcomes, OUTCOMES),
                e.error, e.createdAt, e.createdBy, e.updatedAt, e.updatedBy);
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không ghi được kết quả AI kiểm tra", ex);
        }
    }

    private <T> List<T> read(String value, TypeReference<List<T>> type) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không đọc được kết quả AI kiểm tra", ex);
        }
    }
}
