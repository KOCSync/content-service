package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Bảng draft_ai_reviews. checklist / outcomes lưu JSON (adapter chuyển đổi bằng Jackson). */
@Entity
@Table(name = "draft_ai_reviews")
public class DraftAiReviewJpaEntity {

    @Id
    @Column(name = "id")
    public UUID id;

    @Column(name = "draft_id")
    public UUID draftId;

    @Column(name = "campaign_id")
    public UUID campaignId;

    @Column(name = "koc_id")
    public UUID kocId;

    @Column(name = "business_id")
    public UUID businessId;

    @Column(name = "upload_file_id")
    public UUID uploadFileId;

    @Column(name = "run_no")
    public Integer runNo;

    @Column(name = "submission_id", length = 200)
    public String submissionId;

    @Column(name = "job_id", length = 64)
    public String jobId;

    @Column(name = "status", length = 20)
    public String status;

    @Column(name = "verdict", length = 20)
    public String verdict;

    @Column(name = "engine", length = 20)
    public String engine;

    @Column(name = "summary", columnDefinition = "text")
    public String summary;

    @Column(name = "checklist", columnDefinition = "text")
    public String checklist;

    @Column(name = "outcomes", columnDefinition = "text")
    public String outcomes;

    @Column(name = "error", length = 1000)
    public String error;

    @Column(name = "created_at")
    public Instant createdAt;

    @Column(name = "created_by")
    public String createdBy;

    @Column(name = "updated_at")
    public Instant updatedAt;

    @Column(name = "updated_by")
    public String updatedBy;
}
