package com.influencer.content.core.application.port.in;

import com.influencer.content.core.domain.model.DraftAiReview;

import java.util.UUID;

/**
 * AI kiểm tra bản nháp theo mô tả nhiệm vụ + brand guideline. Chỉ để tham khảo: không đổi trạng thái bản nháp.
 */
public interface DraftAiReviewUseCase {

    int MAX_RUNS_PER_DRAFT = 3;

    /** review = null khi bản nháp chưa chạy lần nào. */
    record View(DraftAiReview review, long runsUsed, int runsLimit) {
    }

    /** KOC chủ bản nháp. Đang có lần chạy dở → trả lần đó (không gọi AI thêm). */
    View start(UUID callerUserId, boolean isKoc, UUID draftId);

    /** KOC chủ / business của chiến dịch / admin. Lần chạy đang dở thì hỏi trạng thái bên AI rồi lưu. */
    View latest(UUID callerBusinessId, UUID callerUserId, boolean isKoc, UUID draftId);
}
