package com.influencer.content.infra.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.influencer.content.core.application.port.out.PostEngagementAuditPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.core.domain.model.PostEngagementAudit;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * koc-scoring đánh giá tương tác ảo: {@code POST /api/v1/engagement/audit} (202) +
 * {@code GET /api/v1/engagement/audit/{jobId}}. Body gửi AI dùng snake_case.
 */
public class PostEngagementAuditAdapter implements PostEngagementAuditPort {

    private static final int MAX_TEXT = 1000;

    private final RestClient client;

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Summary(String summary) {}

    @Override
    public String summarize(List<com.influencer.content.core.domain.service.EngagementSignalRules.Signal> signals,
                            List<String> insufficient) {
        var response = client.post().uri("/api/v1/engagement/summary")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("signals", signals, "insufficient_rules", insufficient, "instruction",
                        "Tóm tắt tín hiệu đã tính bằng tiếng Việt. Nêu rõ luật thiếu dữ liệu. Không tính điểm hoặc kết luận gian lận."))
                .retrieve().body(Summary.class);
        return response == null ? null : response.summary();
    }

    PostEngagementAuditAdapter(RestClient client) {
        this.client = client;
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public Submitted submit(AuditRequest request) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("submission_id", request.submissionId());
        body.put("campaign_id", str(request.campaignId()));
        body.put("koc_id", str(request.kocId()));
        body.put("post_id", str(request.postId()));
        body.put("platform", request.platform());
        body.put("post_url", request.postUrl());
        body.put("published_at", request.publishedAt());
        body.put("current", metricsMap(request.current()));
        body.put("series", request.series() == null ? List.of() : request.series().stream().map(s -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("checked_at", s.checkedAt());
            m.put("views", s.views());
            m.put("likes", s.likes());
            m.put("comments", s.comments());
            m.put("shares", s.shares());
            return m;
        }).toList());
        if (request.baseline() != null) {
            Map<String, Object> b = new LinkedHashMap<>();
            b.put("samples", request.baseline().samples());
            b.put("median_like_rate", request.baseline().medianLikeRate());
            b.put("median_comment_rate", request.baseline().medianCommentRate());
            b.put("median_share_rate", request.baseline().medianShareRate());
            body.put("baseline", b);
        }
        if (request.caption() != null) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("title", cut(request.caption().title()));
            c.put("description", cut(request.caption().description()));
            c.put("hashtags", request.caption().hashtags() == null ? List.of() : request.caption().hashtags());
            body.put("caption", c);
        }
        Accepted accepted = call("gửi AI đánh giá tương tác", () -> client.post()
                .uri("/api/v1/engagement/audit")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Accepted.class));
        if (accepted == null || accepted.jobId() == null) {
            throw new VerificationTemporarilyUnavailableException("AI không trả mã lượt phân tích", null);
        }
        return new Submitted(accepted.jobId(), accepted.status());
    }

    @Override
    public JobResult get(String jobId) {
        Job job;
        try {
            job = client.get().uri("/api/v1/engagement/audit/{jobId}", jobId).retrieve().body(Job.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 404) {
                return new JobResult(null, null, null, null, null, null, null, List.of(), null, true);
            }
            throw unavailable("lấy kết quả đánh giá AI", ex);
        } catch (RestClientException ex) {
            throw unavailable("lấy kết quả đánh giá AI", ex);
        }
        if (job == null) {
            throw new VerificationTemporarilyUnavailableException("AI trả phản hồi rỗng", null);
        }
        List<PostEngagementAudit.Reason> reasons = new ArrayList<>();
        for (Reason r : job.reasons() == null ? List.<Reason>of() : job.reasons()) {
            if (reasons.size() >= 20) break;
            reasons.add(new PostEngagementAudit.Reason(r.code(), cut(r.detail()), r.severity()));
        }
        return new JobResult(job.status(), job.verdict(), job.engine(), job.model(), cut(job.summary()),
                risk(job.botRisk()), job.score(), reasons, job.error(), false);
    }

    private static PostEngagementAudit.BotRisk risk(String value) {
        if (value == null) return null;
        return switch (value.toUpperCase()) {
            case "HIGH" -> PostEngagementAudit.BotRisk.HIGH;
            case "MEDIUM" -> PostEngagementAudit.BotRisk.MEDIUM;
            case "LOW" -> PostEngagementAudit.BotRisk.LOW;
            default -> null;
        };
    }

    private static Map<String, Object> metricsMap(Metrics m) {
        if (m == null) return Map.of();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("views", m.views());
        map.put("likes", m.likes());
        map.put("comments", m.comments());
        map.put("shares", m.shares());
        map.put("engagement_rate", m.engagementRate());
        map.put("like_rate", m.likeRate());
        map.put("comment_rate", m.commentRate());
        map.put("share_rate", m.shareRate());
        return map;
    }

    private static String str(java.util.UUID value) {
        return value == null ? null : value.toString();
    }

    private static String cut(String value) {
        return value == null || value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT);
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
        return new VerificationTemporarilyUnavailableException("AI đánh giá tương tác chưa sẵn sàng khi " + action + code, ex);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Accepted(@JsonProperty("job_id") String jobId, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Reason(String code, String detail, String severity) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Job(String status, String verdict, String engine, String model, String summary,
               @JsonProperty("bot_risk") String botRisk, Integer score, List<Reason> reasons, String error) {
    }
}
