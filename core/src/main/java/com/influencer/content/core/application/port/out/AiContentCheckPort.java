package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.DraftAiReview;

import java.util.List;
import java.util.UUID;

/**
 * koc-scoring {@code POST /api/v1/content/check} + {@code GET /api/v1/content/check/{jobId}} — AI (Gemini) xem
 * video / ảnh và chấm từng tiêu chí. Lỗi mạng / 4xx / 5xx → VerificationTemporarilyUnavailableException.
 */
public interface AiContentCheckPort {

    /** false khi chưa cấu hình AI_SCORING_URL → nút AI kiểm tra trả 503. */
    boolean isConfigured();

    /** status bên AI: queued | processing | done | failed. */
    record Submitted(String jobId, String status) {
    }

    /**
     * @param submissionId idempotent bên AI (gọi lại cùng id → cùng job)
     * @param platform     facebook | instagram | tiktok | youtube
     * @param mediaUrl     link ký https tới video / ảnh
     */
    Submitted submit(String submissionId, UUID draftId, UUID campaignId, UUID kocId, String platform,
                     String mediaUrl, String brandContext, List<DraftAiReview.Criterion> criteria);

    /** notFound = job không còn bên AI. verdict = pass | fail | needs_review. */
    record JobResult(String status, String verdict, String engine, String summary,
                     List<DraftAiReview.Outcome> outcomes, String error, boolean notFound) {
    }

    JobResult get(String jobId);

    AiContentCheckPort NOT_CONFIGURED = new AiContentCheckPort() {
        @Override
        public boolean isConfigured() {
            return false;
        }

        @Override
        public Submitted submit(String submissionId, UUID draftId, UUID campaignId, UUID kocId, String platform,
                                String mediaUrl, String brandContext, List<DraftAiReview.Criterion> criteria) {
            throw new IllegalStateException("AI chưa cấu hình");
        }

        @Override
        public JobResult get(String jobId) {
            throw new IllegalStateException("AI chưa cấu hình");
        }
    };
}
