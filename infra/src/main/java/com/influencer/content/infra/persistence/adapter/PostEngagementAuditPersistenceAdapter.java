package com.influencer.content.infra.persistence.adapter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.PostEngagementAuditRepositoryPort;
import com.influencer.content.core.domain.model.PostEngagementAudit;
import com.influencer.content.infra.persistence.entity.PostEngagementAuditJpaEntity;
import com.influencer.content.infra.persistence.repository.PostEngagementAuditJpaRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
@Transactional(readOnly = true)
public class PostEngagementAuditPersistenceAdapter implements PostEngagementAuditRepositoryPort {

    private static final TypeReference<List<PostEngagementAudit.Reason>> REASONS = new TypeReference<>() {
    };

    private final PostEngagementAuditJpaRepository jpa;
    private final ObjectMapper json = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    public PostEngagementAuditPersistenceAdapter(PostEngagementAuditJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional
    public PostEngagementAudit save(PostEngagementAudit audit) {
        return toDomain(jpa.save(toEntity(audit)));
    }

    @Override
    public Optional<PostEngagementAudit> findLatestByPostId(UUID postId) {
        return jpa.findFirstByPostIdOrderByRunNoDesc(postId).map(this::toDomain);
    }

    @Override
    public Optional<PostEngagementAudit> findByJobId(String jobId) {
        if (jobId == null) return Optional.empty();
        return jpa.findFirstByJobId(jobId).map(this::toDomain);
    }

    @Override
    public long countByPostId(UUID postId) {
        return jpa.countByPostId(postId);
    }

    @Override
    public List<PostEngagementAudit> findPending(int limit) {
        return jpa.findByStatusInOrderByCreatedAtAsc(List.of("QUEUED", "PROCESSING"),
                        PageRequest.of(0, Math.max(1, limit)))
                .stream().map(this::toDomain).toList();
    }

    PostEngagementAuditJpaEntity toEntity(PostEngagementAudit a) {
        PostEngagementAuditJpaEntity e = new PostEngagementAuditJpaEntity();
        e.id = a.getId();
        e.postId = a.getPostId();
        e.campaignId = a.getCampaignId();
        e.kocId = a.getKocId();
        e.runNo = a.getRunNo();
        e.submissionId = a.getSubmissionId();
        e.jobId = a.getJobId();
        e.status = a.getStatus().name();
        e.botRisk = a.getBotRisk() == null ? null : a.getBotRisk().name();
        e.score = a.getScore();
        e.verdict = a.getVerdict();
        e.engine = a.getEngine();
        e.model = a.getModel();
        e.summary = a.getSummary();
        e.reasons = write(a.getReasons());
        e.error = a.getError();
        e.createdAt = a.getCreatedAt();
        e.createdBy = a.getCreatedBy();
        e.updatedAt = a.getUpdatedAt();
        e.updatedBy = a.getUpdatedBy();
        return e;
    }

    PostEngagementAudit toDomain(PostEngagementAuditJpaEntity e) {
        return PostEngagementAudit.restore(e.id, e.postId, e.campaignId, e.kocId,
                e.runNo == null ? 0 : e.runNo, e.submissionId, e.jobId,
                PostEngagementAudit.Status.valueOf(e.status),
                e.botRisk == null ? null : PostEngagementAudit.BotRisk.valueOf(e.botRisk),
                e.score, e.verdict, e.engine, e.model, e.summary, read(e.reasons), e.error,
                e.createdAt, e.createdBy, e.updatedAt, e.updatedBy);
    }

    private String write(List<PostEngagementAudit.Reason> reasons) {
        if (reasons == null || reasons.isEmpty()) return null;
        try {
            return json.writeValueAsString(reasons);
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private List<PostEngagementAudit.Reason> read(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        try {
            List<PostEngagementAudit.Reason> parsed = json.readValue(raw, REASONS);
            return parsed == null ? List.of() : parsed;
        } catch (JsonProcessingException ex) {
            return List.of();
        }
    }
}
