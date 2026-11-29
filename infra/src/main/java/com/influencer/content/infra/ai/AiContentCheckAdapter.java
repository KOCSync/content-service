package com.influencer.content.infra.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.influencer.content.core.application.port.out.AiContentCheckPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.DraftAiReview;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * koc-scoring duyệt content: {@code POST /api/v1/content/check} (202, xếp hàng cho worker Gemini) và
 * {@code GET /api/v1/content/check/{jobId}}. Mỗi tiêu chí gửi dạng {@code visual} (mô tả tự nhiên, ≤ 300 ký tự).
 * Body bên AI dùng snake_case.
 */
public class AiContentCheckAdapter implements AiContentCheckPort {

    static final int MAX_BRAND_CONTEXT = 300;
    private static final int MAX_EVIDENCE = 5;
    private static final int MAX_TEXT = 500;

    private final RestClient client;

    AiContentCheckAdapter(RestClient client) {
        this.client = client;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public Submitted submit(String submissionId, UUID draftId, UUID campaignId, UUID kocId, String platform,
                            String mediaUrl, String brandContext, List<DraftAiReview.Criterion> criteria) {
        Map<String, Object> checklist = new LinkedHashMap<>();
        checklist.put("version", 1);
        if (brandContext != null && !brandContext.isBlank()) {
            String ctx = brandContext.strip();
            checklist.put("brand_context", ctx.length() > MAX_BRAND_CONTEXT ? ctx.substring(0, MAX_BRAND_CONTEXT) : ctx);
        }
        checklist.put("criteria", criteria.stream().map(c -> Map.of(
                "id", c.id(), "type", "visual", "required", true, "text", c.text())).toList());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("submission_id", submissionId);
        body.put("campaign_id", String.valueOf(campaignId));
        body.put("koc_id", String.valueOf(kocId));
        body.put("post", Map.of("post_id", String.valueOf(draftId), "platform", platform));
        body.put("video_url", mediaUrl);
        body.put("checklist", checklist);
        Accepted accepted = call("gửi AI kiểm tra", () -> client.post().uri("/api/v1/content/check")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Accepted.class));
        if (accepted == null || accepted.jobId() == null) {
            throw new VerificationTemporarilyUnavailableException("AI không trả mã lượt kiểm tra", null);
        }
        return new Submitted(accepted.jobId(), accepted.status());
    }

    @Override
    public JobResult get(String jobId) {
        Job job;
        try {
            job = client.get().uri("/api/v1/content/check/{jobId}", jobId).retrieve().body(Job.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                return new JobResult(null, null, null, null, List.of(), null, true);
            }
            throw unavailable("lấy kết quả AI", ex);
        } catch (RestClientException ex) {
            throw unavailable("lấy kết quả AI", ex);
        }
        if (job == null) {
            throw new VerificationTemporarilyUnavailableException("AI trả phản hồi rỗng", null);
        }
        return toResult(job);
    }

    static JobResult toResult(Job job) {
        List<DraftAiReview.Outcome> outcomes = new ArrayList<>();
        for (Criterion c : job.criteria() == null ? List.<Criterion>of() : job.criteria()) {
            List<DraftAiReview.Evidence> evidence = new ArrayList<>();
            for (Evidence e : c.evidence() == null ? List.<Evidence>of() : c.evidence()) {
                if (evidence.size() >= MAX_EVIDENCE) {
                    break;
                }
                evidence.add(new DraftAiReview.Evidence(e.source(), cut(e.text()), e.timestamp()));
            }
            outcomes.add(new DraftAiReview.Outcome(c.id(), c.result(), cut(c.detail()), evidence));
        }
        return new JobResult(job.status(), job.verdict(), job.engine(), cut(job.summary()), outcomes, job.error(),
                false);
    }

    private static String cut(String s) {
        return s == null || s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT);
    }

    private static <T> T call(String action, java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientException ex) {
            throw unavailable(action, ex);
        }
    }

    /** Không đính kèm body phản hồi của AI vào message (có thể dài / chứa dữ liệu). */
    private static VerificationTemporarilyUnavailableException unavailable(String action, Exception ex) {
        String code = ex instanceof RestClientResponseException r ? " (HTTP " + r.getStatusCode().value() + ")" : "";
        return new VerificationTemporarilyUnavailableException("AI kiểm tra chưa sẵn sàng khi " + action + code, ex);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Accepted(@JsonProperty("job_id") String jobId, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Evidence(String source, String text, String timestamp) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Criterion(String id, String result, String detail, List<Evidence> evidence) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Job(String status, String verdict, String engine, String summary, List<Criterion> criteria,
               String error) {
    }
}
