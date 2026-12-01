package com.influencer.content.infra.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Bảng post_engagement_audits. reasons lưu JSON (adapter chuyển đổi bằng Jackson). */
@Entity
@Table(name = "post_engagement_audits")
public class PostEngagementAuditJpaEntity {

    @Id
    @Column(name = "id")
    public UUID id;

    @Column(name = "post_id", nullable = false)
    public UUID postId;

    @Column(name = "campaign_id")
    public UUID campaignId;

    @Column(name = "koc_id")
    public UUID kocId;

    @Column(name = "run_no", nullable = false)
    public Integer runNo;

    @Column(name = "submission_id", length = 200)
    public String submissionId;

    @Column(name = "job_id", length = 64)
    public String jobId;

    @Column(name = "status", length = 20, nullable = false)
    public String status;

    @Column(name = "bot_risk", length = 20)
    public String botRisk;

    @Column(name = "score")
    public Integer score;

    @Column(name = "verdict", length = 20)
    public String verdict;

    @Column(name = "engine", length = 20)
    public String engine;

    @Column(name = "model", length = 60)
    public String model;

    @Column(name = "summary", columnDefinition = "text")
    public String summary;

    @Column(name = "reasons", columnDefinition = "text")
    public String reasons;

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
