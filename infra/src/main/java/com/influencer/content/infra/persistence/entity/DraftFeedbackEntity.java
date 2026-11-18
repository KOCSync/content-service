package com.influencer.content.infra.persistence.entity;

import com.influencer.content.core.domain.model.DraftFeedback;
import com.influencer.content.core.domain.model.FeedbackDecision;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * JPA entity khớp bảng {@code draft_feedbacks} (Liquibase 004 tạo).
 * Bất biến — append-only, không update (BR-3.4).
 */
@Entity
@Table(name = "draft_feedbacks")
public class DraftFeedbackEntity {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "draft_id", nullable = false)
    private UUID draftId;

    @Column(name = "reviewer_id")
    private UUID reviewerId;

    @Column(name = "comment")
    private String comment;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false)
    private FeedbackDecision decision;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected DraftFeedbackEntity() {
    }

    public static DraftFeedbackEntity from(DraftFeedback feedback) {
        DraftFeedbackEntity entity = new DraftFeedbackEntity();
        entity.id = feedback.getId();
        entity.draftId = feedback.getDraftId();
        entity.reviewerId = feedback.getReviewerId();
        entity.comment = feedback.getComment();
        entity.decision = feedback.getDecision();
        entity.createdAt = feedback.getCreatedAt() == null
                ? null
                : LocalDateTime.ofInstant(feedback.getCreatedAt(), ZoneOffset.UTC);
        return entity;
    }

    public DraftFeedback toDomain() {
        return DraftFeedback.restore(id, draftId, reviewerId, comment, decision,
                createdAt.toInstant(ZoneOffset.UTC));
    }
}
