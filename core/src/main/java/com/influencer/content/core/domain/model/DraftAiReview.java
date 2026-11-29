package com.influencer.content.core.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Một lần AI kiểm tra bản nháp (koc-scoring {@code /api/v1/content/check}, Gemini xem video / ảnh).
 *
 * <p>Chỉ là đánh giá khách quan để tham khảo: KHÔNG đổi trạng thái bản nháp. Business vẫn là người duyệt cuối.</p>
 */
public class DraftAiReview {

    public enum Status { QUEUED, PROCESSING, DONE, FAILED }

    /** Tiêu chí gửi AI: group = task (mô tả nhiệm vụ) | guideline (brand guideline của chiến dịch). */
    public record Criterion(String id, String group, String text) {
    }

    public record Evidence(String source, String text, String timestamp) {
    }

    /** result = pass | fail | uncertain (cần người xem). */
    public record Outcome(String id, String result, String detail, List<Evidence> evidence) {
    }

    private final UUID id;
    private final UUID draftId;
    private final UUID campaignId;
    private final UUID kocId;
    private final UUID businessId;
    /** Tệp đã kiểm (upload-service). null với lượt tạo trước khi có tính năng thay tệp = tệp lúc đó. */
    private final UUID fileId;
    private final int runNo;
    private final String submissionId;
    private final String jobId;
    private final List<Criterion> checklist;
    private final Instant createdAt;
    private final String createdBy;
    private Status status;
    private String verdict;
    private String engine;
    private String summary;
    private List<Outcome> outcomes;
    private String error;
    private Instant updatedAt;
    private String updatedBy;

    @SuppressWarnings("java:S107")
    private DraftAiReview(UUID id, UUID draftId, UUID campaignId, UUID kocId, UUID businessId, UUID fileId, int runNo,
                          String submissionId, String jobId, List<Criterion> checklist, Status status,
                          String verdict, String engine, String summary, List<Outcome> outcomes, String error,
                          Instant createdAt, String createdBy, Instant updatedAt, String updatedBy) {
        this.id = Objects.requireNonNull(id, "id");
        this.draftId = Objects.requireNonNull(draftId, "draftId");
        this.campaignId = campaignId;
        this.kocId = kocId;
        this.businessId = businessId;
        this.fileId = fileId;
        this.runNo = runNo;
        this.submissionId = submissionId;
        this.jobId = jobId;
        this.checklist = List.copyOf(checklist == null ? List.of() : checklist);
        this.status = Objects.requireNonNull(status, "status");
        this.verdict = verdict;
        this.engine = engine;
        this.summary = summary;
        this.outcomes = List.copyOf(outcomes == null ? List.of() : outcomes);
        this.error = error;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
    }

    @SuppressWarnings("java:S107")
    public static DraftAiReview create(UUID draftId, UUID campaignId, UUID kocId, UUID businessId, UUID fileId,
                                      int runNo, String submissionId, String jobId, List<Criterion> checklist,
                                      Status status, Instant now, String actor) {
        return new DraftAiReview(UUID.randomUUID(), draftId, campaignId, kocId, businessId, fileId, runNo, submissionId,
                jobId, checklist, status, null, null, null, List.of(), null, now, actor, now, actor);
    }

    @SuppressWarnings("java:S107")
    public static DraftAiReview restore(UUID id, UUID draftId, UUID campaignId, UUID kocId, UUID businessId,
                                       UUID fileId, int runNo, String submissionId, String jobId, List<Criterion> checklist,
                                       Status status, String verdict, String engine, String summary,
                                       List<Outcome> outcomes, String error, Instant createdAt, String createdBy,
                                       Instant updatedAt, String updatedBy) {
        return new DraftAiReview(id, draftId, campaignId, kocId, businessId, fileId, runNo, submissionId, jobId, checklist,
                status, verdict, engine, summary, outcomes, error, createdAt, createdBy, updatedAt, updatedBy);
    }

    /** Lượt này kiểm đúng tệp hiện tại của bản nháp chưa (null = lượt cũ, trước khi có thay tệp → coi là khớp). */
    public boolean isFor(UUID currentFileId) {
        return fileId == null || fileId.equals(currentFileId);
    }

    public boolean isPending() {
        return status == Status.QUEUED || status == Status.PROCESSING;
    }

    /** Cập nhật theo trạng thái job bên AI. */
    public void track(Status newStatus, String verdict, String engine, String summary, List<Outcome> outcomes,
                      String error, Instant now, String actor) {
        if (!isPending()) {
            return;
        }
        this.status = Objects.requireNonNull(newStatus, "newStatus");
        if (newStatus == Status.DONE) {
            this.verdict = verdict;
            this.engine = engine;
            this.summary = summary;
            this.outcomes = List.copyOf(outcomes == null ? List.of() : outcomes);
        }
        if (newStatus == Status.FAILED) {
            this.error = error;
        }
        this.updatedAt = now;
        this.updatedBy = actor;
    }

    public void fail(String error, Instant now, String actor) {
        track(Status.FAILED, null, null, null, null, error, now, actor);
    }

    public int passedCount() {
        return (int) outcomes.stream().filter(o -> "pass".equals(o.result())).count();
    }

    public UUID getId() { return id; }
    public UUID getDraftId() { return draftId; }
    public UUID getCampaignId() { return campaignId; }
    public UUID getKocId() { return kocId; }
    public UUID getBusinessId() { return businessId; }
    public UUID getFileId() { return fileId; }
    public int getRunNo() { return runNo; }
    public String getSubmissionId() { return submissionId; }
    public String getJobId() { return jobId; }
    public List<Criterion> getChecklist() { return checklist; }
    public Status getStatus() { return status; }
    public String getVerdict() { return verdict; }
    public String getEngine() { return engine; }
    public String getSummary() { return summary; }
    public List<Outcome> getOutcomes() { return outcomes; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public String getCreatedBy() { return createdBy; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getUpdatedBy() { return updatedBy; }
}
