package com.influencer.content.infra.campaign;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.influencer.content.core.application.port.out.DraftBriefPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * campaign-service bằng JWT của KOC đang đăng nhập (giống CampaignOwnerAdapter):
 * {@code GET /api/v1/campaigns/{id}} (tên, brand guideline, nền tảng) và {@code GET /api/v1/tasks/mine}
 * (mô tả nhiệm vụ — duyệt từng trang tới khi gặp task).
 */
@Component
public class DraftBriefAdapter implements DraftBriefPort {

    static final int PAGE_SIZE = 50;
    static final int MAX_PAGES = 20;

    private final RestClient client;

    public DraftBriefAdapter(@Value("${app.campaign.base-url}") String baseUrl) {
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    @Override
    public Brief brief(UUID campaignId, UUID taskId) {
        String token = bearer();
        Campaign campaign = get("/api/v1/campaigns/{id}", token, Campaign.class, campaignId);
        if (campaign == null || !campaignId.equals(campaign.id())) {
            throw unavailable(null);
        }
        Task task = taskId == null ? null : findTask(token, campaignId, taskId);
        String platform = campaign.targetPlatforms() == null || campaign.targetPlatforms().isEmpty() ? null
                : campaign.targetPlatforms().get(0).toLowerCase(Locale.ROOT);
        return new Brief(campaign.name(), campaign.requirement() == null ? null : campaign.requirement().brandGuidelines(),
                platform, task == null ? null : task.title(), task == null ? null : task.description());
    }

    private Task findTask(String token, UUID campaignId, UUID taskId) {
        for (int page = 0; page < MAX_PAGES; page++) {
            TaskPage p = get("/api/v1/tasks/mine?page={page}&size={size}", token, TaskPage.class, page, PAGE_SIZE);
            List<Task> items = p == null || p.items() == null ? List.of() : p.items();
            for (Task t : items) {
                if (taskId.equals(t.id())) {
                    if (t.campaignId() != null && !campaignId.equals(t.campaignId())) {
                        throw new OperationNotPermittedException("Nhiệm vụ không thuộc chiến dịch của bản nháp");
                    }
                    return t;
                }
            }
            if (items.size() < PAGE_SIZE || (long) (page + 1) * PAGE_SIZE >= p.totalElements()) {
                break;
            }
        }
        throw new OperationNotPermittedException("Không tìm thấy nhiệm vụ của bản nháp trong danh sách của KOC");
    }

    private <T> T get(String uri, String token, Class<T> type, Object... vars) {
        try {
            return client.get().uri(uri, vars).headers(h -> h.setBearerAuth(token)).retrieve().body(type);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError() && ex.getStatusCode().value() != 429) {
                throw new OperationNotPermittedException("Không có quyền xem yêu cầu của chiến dịch");
            }
            throw unavailable(ex);
        } catch (RestClientException ex) {
            throw unavailable(ex);
        }
    }

    private static String bearer() {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
            throw new OperationNotPermittedException("Cần đăng nhập để lấy yêu cầu chiến dịch");
        }
        return jwt.getToken().getTokenValue();
    }

    private static VerificationTemporarilyUnavailableException unavailable(Throwable cause) {
        return new VerificationTemporarilyUnavailableException("Chưa lấy được yêu cầu của chiến dịch", cause);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Requirement(String brandGuidelines) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Campaign(UUID id, String name, Requirement requirement, List<String> targetPlatforms) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Task(UUID id, String title, String description, UUID campaignId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record TaskPage(List<Task> items, long totalElements) {
    }
}
