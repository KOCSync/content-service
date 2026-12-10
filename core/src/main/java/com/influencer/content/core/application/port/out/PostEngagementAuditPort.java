package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.PostEngagementAudit;

import java.util.List;
import java.util.UUID;

/**
 * koc-scoring {@code POST /api/v1/engagement/audit} + {@code GET /api/v1/engagement/audit/{jobId}}.
 *
 * <p>AI đọc số liệu tổng hợp (view/like/comment/share, chuỗi snapshot, baseline của KOC,
 * caption) để đánh giá dấu hiệu tương tác ảo/spam. Lỗi mạng / 4xx / 5xx →
 * {@link com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException}.</p>
 */
public interface PostEngagementAuditPort {
    default String summarize(List<com.influencer.content.core.domain.service.EngagementSignalRules.Signal> signals,
                             List<String> insufficient) {
        return null;
    }

    /** false khi chưa cấu hình AI_SCORING_URL → controller trả 503. */
    boolean isConfigured();

    /** Một điểm đo trong chuỗi thời gian gửi cho AI. */
    record Sample(String checkedAt, Integer views, Integer likes, Integer comments, Integer shares) { }

    /** Số liệu tổng hợp + baseline của KOC. */
    record Metrics(Integer views, Integer likes, Integer comments, Integer shares,
                   Double engagementRate, Double likeRate, Double commentRate, Double shareRate) { }

    record Baseline(int samples, Double medianLikeRate, Double medianCommentRate,
                    Double medianShareRate) { }

    record Caption(String title, String description, java.util.List<String> hashtags) { }

    record AuditRequest(String submissionId, UUID postId, UUID campaignId, UUID kocId,
                        String platform, String postUrl, String publishedAt,
                        Metrics current, java.util.List<Sample> series, Baseline baseline, Caption caption) { }

    record Submitted(String jobId, String status) { }

    /** status = queued | processing | done | failed. */
    record JobResult(String status, String verdict, String engine, String model, String summary,
                     PostEngagementAudit.BotRisk botRisk, Integer score,
                     java.util.List<PostEngagementAudit.Reason> reasons, String error, boolean notFound) { }

    /** @return job id từ bên AI (cùng submissionId ⇒ cùng job). */
    Submitted submit(AuditRequest request);

    JobResult get(String jobId);

    PostEngagementAuditPort NOT_CONFIGURED = new PostEngagementAuditPort() {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public Submitted submit(AuditRequest request) {
            throw new IllegalStateException("AI đánh giá tương tác chưa được cấu hình");
        }

        @Override
        public JobResult get(String jobId) {
            throw new IllegalStateException("AI đánh giá tương tác chưa được cấu hình");
        }
    };
}
