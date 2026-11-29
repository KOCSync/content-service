package com.influencer.content.api.web.dto;

import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import com.influencer.content.core.domain.model.DraftAiReview;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * AI kiểm tra bản nháp. review = null khi chưa chạy lần nào. Chỉ tham khảo — business duyệt cuối.
 * criteria[].result = pass | fail | uncertain (cần người xem); null khi lượt chưa xong.
 */
public record DraftAiReviewResponse(UUID draftId, long runsUsed, int runsLimit, Review review) {

    public record Evidence(String source, String text, String timestamp) {
    }

    /** group: task (mô tả nhiệm vụ) | guideline (brand guideline). */
    public record Item(String id, String group, String text, String result, String detail, List<Evidence> evidence) {
    }

    /** status: queued | processing | done | failed. */
    public record Review(UUID id, int runNo, String status, String verdict, String engine, String summary,
                         int passed, int total, String error, Instant createdAt, Instant updatedAt,
                         List<Item> criteria) {
    }

    public static DraftAiReviewResponse from(UUID draftId, DraftAiReviewUseCase.View view) {
        return new DraftAiReviewResponse(draftId, view.runsUsed(), view.runsLimit(),
                view.review() == null ? null : review(view.review()));
    }

    private static Review review(DraftAiReview r) {
        Map<String, DraftAiReview.Outcome> byId = r.getOutcomes().stream()
                .collect(Collectors.toMap(DraftAiReview.Outcome::id, Function.identity(), (a, b) -> a));
        boolean done = r.getStatus() == DraftAiReview.Status.DONE;
        List<Item> items = r.getChecklist().stream().map(c -> {
            DraftAiReview.Outcome o = byId.get(c.id());
            if (o == null) {
                return new Item(c.id(), c.group(), c.text(), done ? "uncertain" : null,
                        done ? "AI không trả kết quả cho tiêu chí này" : null, List.of());
            }
            List<Evidence> evidence = o.evidence() == null ? List.of() : o.evidence().stream()
                    .map(e -> new Evidence(e.source(), e.text(), e.timestamp())).toList();
            return new Item(c.id(), c.group(), c.text(), o.result(), o.detail(), evidence);
        }).toList();
        return new Review(r.getId(), r.getRunNo(), r.getStatus().name().toLowerCase(Locale.ROOT), r.getVerdict(),
                r.getEngine(), r.getSummary(), r.passedCount(), r.getChecklist().size(), r.getError(),
                r.getCreatedAt(), r.getUpdatedAt(), items);
    }
}
