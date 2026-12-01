package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Đánh giá tương tác ảo / spam của một bài đăng bằng AI (koc-scoring).
 *
 * <p>Chỉ mang tính tham khảo: KHÔNG đổi trạng thái {@code published_posts}.</p>
 *
 * <p>{@code score}: 0 = đáng tin, 100 = rất đáng ngờ.</p>
 */
public final class PostEngagementAudit {

    public enum Status { QUEUED, PROCESSING, DONE, FAILED }

    public enum BotRisk { LOW, MEDIUM, HIGH }

    /** Một dấu hiệu AI phát hiện (code ổn định + diễn giải + mức độ). */
    public record Reason(String code, String detail, String severity) {
        public Reason {
            if (code == null || code.isBlank()) {
                throw new IllegalArgumentException("reason.code không được để trống");
            }
        }
    }

    private static final int MAX_TEXT = 1000;

    private final UUID id;
    private final UUID postId;
    private final UUID campaignId;
    private final UUID kocId;
    private final int runNo;
    private final String submissionId;
    private final String jobId;
    private Status status;
    private BotRisk botRisk;
    private Integer score;
    private String verdict;
    private String engine;
    private String model;
    private String summary;
    private List<Reason> reasons;
    private String error;
    private final Instant createdAt;
    private final String createdBy;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("java:S107")
    private PostEngagementAudit(UUID id, UUID postId, UUID campaignId, UUID kocId, int runNo, String submissionId,
                                String jobId, Status status, BotRisk botRisk, Integer score, String verdict,
                                String engine, String model, String summary, List<Reason> reasons, String error,
                                Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        if (postId == null) throw new IllegalArgumentException("postId không được để trống");
        this.id = id;
        this.postId = postId;
        this.campaignId = campaignId;
        this.kocId = kocId;
        this.runNo = runNo;
        this.submissionId = submissionId;
        this.jobId = jobId;
        this.status = Objects.requireNonNull(status, "status");
        this.botRisk = botRisk;
        this.score = score;
        this.verdict = verdict;
        this.engine = engine;
        this.model = model;
        this.summary = cut(summary);
        this.reasons = List.copyOf(reasons == null ? List.of() : reasons);
        this.error = cut(error);
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    public static PostEngagementAudit create(UUID postId, UUID campaignId, UUID kocId, int runNo,
                                             String submissionId, String jobId, Status status,
                                             Instant now, String actor) {
        return new PostEngagementAudit(UUID.randomUUID(), postId, campaignId, kocId, runNo, submissionId, jobId,
                status, null, null, null, null, null, null, List.of(), null, now, actor, now, actor);
    }

    @SuppressWarnings("java:S107")
    public static PostEngagementAudit restore(UUID id, UUID postId, UUID campaignId, UUID kocId, int runNo,
                                              String submissionId, String jobId, Status status, BotRisk botRisk,
                                              Integer score, String verdict, String engine, String model,
                                              String summary, List<Reason> reasons, String error,
                                              Instant createdAt, String createdBy, Instant updatedAt,
                                              String updatedBy) {
        return new PostEngagementAudit(id, postId, campaignId, kocId, runNo, submissionId, jobId, status, botRisk,
                score, verdict, engine, model, summary, reasons, error, createdAt, createdBy, updatedAt, updatedBy);
    }

    public boolean isPending() {
        return status == Status.QUEUED || status == Status.PROCESSING;
    }

    /** Cập nhật theo trạng thái job của bên AI. Không đổi khi đã kết thúc. */
    public void track(Status newStatus, BotRisk botRisk, Integer score, String verdict, String engine, String model,
                      String summary, List<Reason> reasons, String error, Instant now, String actor) {
        if (!isPending()) {
            return;
        }
        this.status = Objects.requireNonNull(newStatus, "newStatus");
        if (newStatus == Status.DONE) {
            this.botRisk = botRisk;
            this.score = clampScore(score);
            this.verdict = verdict;
            this.engine = engine;
            this.model = model;
            this.summary = cut(summary);
            this.reasons = List.copyOf(reasons == null ? List.of() : reasons);
            this.error = null;
        }
        if (newStatus == Status.FAILED) {
            this.error = cut(error);
        }
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void fail(String error, Instant now, String actor) {
        track(Status.FAILED, null, null, null, null, null, null, null, error, now, actor);
    }

    private static Integer clampScore(Integer value) {
        if (value == null) return null;
        return Math.max(0, Math.min(100, value));
    }

    private static String cut(String value) {
        if (value == null) return null;
        return value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT);
    }

    public UUID getId() { return id; }
    public UUID getPostId() { return postId; }
    public UUID getCampaignId() { return campaignId; }
    public UUID getKocId() { return kocId; }
    public int getRunNo() { return runNo; }
    public String getSubmissionId() { return submissionId; }
    public String getJobId() { return jobId; }
    public Status getStatus() { return status; }
    public BotRisk getBotRisk() { return botRisk; }
    public Integer getScore() { return score; }
    public String getVerdict() { return verdict; }
    public String getEngine() { return engine; }
    public String getModel() { return model; }
    public String getSummary() { return summary; }
    public List<Reason> getReasons() { return reasons; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getUpdatedBy() { return updatedBy; }
}
