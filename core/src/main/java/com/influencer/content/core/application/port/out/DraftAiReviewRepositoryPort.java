package com.influencer.content.core.application.port.out;

import com.influencer.content.core.domain.model.DraftAiReview;

import java.util.Optional;
import java.util.UUID;

public interface DraftAiReviewRepositoryPort {

    DraftAiReview save(DraftAiReview review);

    /** Lần chạy mới nhất của bản nháp. */
    Optional<DraftAiReview> findLatestByDraftId(UUID draftId);

    long countByDraftId(UUID draftId);

    /** Số lượt đã chạy cho tệp hiện tại (lượt cũ không ghi tệp = tệp hiện tại). */
    long countByDraftIdForFile(UUID draftId, UUID fileId);
}
