package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.domain.model.DraftAiReview;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DraftAiReviewPersistenceAdapterTest {

    private final DraftAiReviewPersistenceAdapter adapter = new DraftAiReviewPersistenceAdapter(null);

    @Test
    void checklistAndOutcomesRoundTripAsJsonWithAuditColumns() {
        Instant now = Instant.parse("2026-11-29T03:00:00Z");
        UUID file = UUID.randomUUID();
        DraftAiReview review = DraftAiReview.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), file, 2, "draft-x-2", "job-1", List.of(
                        new DraftAiReview.Criterion("T1", "task", "Có cảnh thoa son \"đỏ\" lên môi"),
                        new DraftAiReview.Criterion("G1", "guideline", "Ánh sáng tự nhiên")),
                DraftAiReview.Status.QUEUED, now, "koc:u1");
        review.track(DraftAiReview.Status.DONE, "needs_review", "gemini", "tóm tắt", List.of(
                new DraftAiReview.Outcome("T1", "pass", "gemini (visual)",
                        List.of(new DraftAiReview.Evidence("visual", "thoa son", "00:14"))),
                new DraftAiReview.Outcome("G1", "uncertain", null, List.of())), null, now.plusSeconds(20),
                "content-service:ai-review");

        var entity = adapter.toEntity(review);
        assertThat(entity.status).isEqualTo("DONE");
        assertThat(entity.createdBy).isEqualTo("koc:u1");
        assertThat(entity.updatedBy).isEqualTo("content-service:ai-review");
        assertThat(entity.updatedAt).isEqualTo(now.plusSeconds(20));

        DraftAiReview back = adapter.toDomain(entity);
        assertThat(back.getChecklist()).isEqualTo(review.getChecklist());
        assertThat(back.getOutcomes()).isEqualTo(review.getOutcomes());
        assertThat(back.passedCount()).isEqualTo(1);
        assertThat(back.getRunNo()).isEqualTo(2);
        assertThat(back.isPending()).isFalse();
        assertThat(back.getFileId()).isEqualTo(file);
        assertThat(entity.uploadFileId).isEqualTo(file);
        assertThat(back.isFor(file)).isTrue();
        assertThat(back.isFor(UUID.randomUUID())).isFalse();
    }
}
