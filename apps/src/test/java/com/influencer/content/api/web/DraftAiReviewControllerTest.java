package com.influencer.content.api.web;

import com.influencer.content.api.security.SecurityConfig;
import com.influencer.content.api.security.WebSecurityProperties;
import com.influencer.content.core.application.port.in.DraftAiReviewUseCase;
import com.influencer.content.core.domain.exception.ConflictException;
import com.influencer.content.core.domain.model.DraftAiReview;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Quyền: KOC chạy AI kiểm tra; business chỉ xem. Response gộp text tiêu chí + kết quả AI. */
@WebMvcTest(controllers = DraftAiReviewController.class)
@Import(SecurityConfig.class)
@EnableConfigurationProperties(WebSecurityProperties.class)
class DraftAiReviewControllerTest {

    private static final UUID BIZ = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID DRAFT = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private FakeUseCase useCase;

    @TestConfiguration
    static class Config {
        @Bean
        FakeUseCase fakeAiReviewUseCase() {
            return new FakeUseCase();
        }
    }

    static final class FakeUseCase implements DraftAiReviewUseCase {
        UUID capturedUser;
        UUID capturedBusiness;
        Boolean capturedIsKoc;
        RuntimeException startError;

        static DraftAiReview review() {
            Instant now = Instant.parse("2026-11-29T03:00:00Z");
            DraftAiReview r = DraftAiReview.create(DRAFT, UUID.randomUUID(), UUID.randomUUID(), BIZ, UUID.randomUUID(), 1, "draft-1",
                    "job-1", List.of(new DraftAiReview.Criterion("T1", "task", "Có cảnh thoa son lên môi"),
                            new DraftAiReview.Criterion("G1", "guideline", "Ánh sáng tự nhiên")),
                    DraftAiReview.Status.QUEUED, now, "koc:x");
            r.track(DraftAiReview.Status.DONE, "needs_review", "gemini", "KOC swatch son", List.of(
                    new DraftAiReview.Outcome("T1", "pass", null,
                            List.of(new DraftAiReview.Evidence("visual", "thoa son", "00:14")))), null, now, "ai");
            return r;
        }

        @Override
        public View start(UUID callerUserId, boolean isKoc, UUID draftId) {
            capturedUser = callerUserId;
            capturedIsKoc = isKoc;
            if (startError != null) {
                throw startError;
            }
            return new View(review(), 1, MAX_RUNS_PER_DRAFT);
        }

        @Override
        public View latest(UUID callerBusinessId, UUID callerUserId, boolean isKoc, UUID draftId) {
            capturedBusiness = callerBusinessId;
            capturedIsKoc = isKoc;
            return new View(review(), 1, MAX_RUNS_PER_DRAFT);
        }
    }

    @Test
    void kocStartsAndGetsMergedCriteria() throws Exception {
        mockMvc.perform(post("/api/v1/content-drafts/{id}/ai-review", DRAFT).with(TestTokens.koc()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.runsUsed").value(1))
                .andExpect(jsonPath("$.runsLimit").value(3))
                .andExpect(jsonPath("$.review.status").value("done"))
                .andExpect(jsonPath("$.review.passed").value(1))
                .andExpect(jsonPath("$.review.total").value(2))
                .andExpect(jsonPath("$.review.criteria[0].text").value("Có cảnh thoa son lên môi"))
                .andExpect(jsonPath("$.review.criteria[0].result").value("pass"))
                .andExpect(jsonPath("$.review.criteria[0].evidence[0].timestamp").value("00:14"))
                .andExpect(jsonPath("$.review.criteria[1].group").value("guideline"))
                .andExpect(jsonPath("$.review.criteria[1].result").value("uncertain"));   // AI không trả → cần người xem
        assertThat(useCase.capturedUser).isEqualTo(TestTokens.USER_ID);
        assertThat(useCase.capturedIsKoc).isTrue();
    }

    @Test
    void businessCannotStartButCanRead() throws Exception {
        mockMvc.perform(post("/api/v1/content-drafts/{id}/ai-review", DRAFT).with(TestTokens.business(BIZ)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/content-drafts/{id}/ai-review", DRAFT).with(TestTokens.business(BIZ)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.review.engine").value("gemini"));
        assertThat(useCase.capturedBusiness).isEqualTo(BIZ);
        assertThat(useCase.capturedIsKoc).isFalse();
    }

    @Test
    void runLimitIs409() throws Exception {
        useCase.startError = new ConflictException("hết lượt");
        mockMvc.perform(post("/api/v1/content-drafts/{id}/ai-review", DRAFT).with(TestTokens.koc()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CNT_003"));
        useCase.startError = null;
    }
}
