package com.influencer.content.infra.campaign;

import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.application.port.out.CampaignStatusPort;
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
import java.util.UUID;

/**
 * Đọc campaign từ campaign-service {@code GET /api/v1/campaigns/{id}} bằng JWT của người gọi:
 * chủ campaign (businessId) và trạng thái hiện tại (status). Timeout 2s kết nối / 3s đọc;
 * lỗi mạng, 5xx, 429 → 503; 4xx khác → 403.
 */
@Component
public class CampaignOwnerAdapter implements CampaignOwnerPort, CampaignStatusPort {

    private final RestClient client;

    public CampaignOwnerAdapter(@Value("${app.campaign.base-url}") String baseUrl) {
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    @Override
    public UUID requireBusinessId(UUID campaignId) {
        CampaignView campaign = fetch(campaignId, "Chưa xác minh được chủ chiến dịch");
        if (campaign.businessId() == null) {
            throw unavailable("Chưa xác minh được chủ chiến dịch", null);
        }
        return campaign.businessId();
    }

    @Override
    public String requireStatus(UUID campaignId) {
        String message = "Chưa kiểm tra được trạng thái chiến dịch, vui lòng thử lại sau";
        CampaignView campaign = fetch(campaignId, message);
        if (campaign.status() == null || campaign.status().isBlank()) {
            throw unavailable(message, null);
        }
        return campaign.status();
    }

    private CampaignView fetch(UUID campaignId, String unavailableMessage) {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt)) {
            throw new OperationNotPermittedException("Cần đăng nhập để xác minh chiến dịch");
        }
        CampaignView campaign;
        try {
            campaign = client.get().uri("/api/v1/campaigns/{id}", campaignId)
                    .headers(headers -> headers.setBearerAuth(jwt.getToken().getTokenValue()))
                    .retrieve().body(CampaignView.class);
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().is4xxClientError() && ex.getStatusCode().value() != 429) {
                throw new OperationNotPermittedException("Không có quyền truy cập chiến dịch");
            }
            throw unavailable(unavailableMessage, ex);
        } catch (RestClientException ex) {
            throw unavailable(unavailableMessage, ex);
        }
        if (campaign == null || !campaignId.equals(campaign.id())) {
            throw unavailable(unavailableMessage, null);
        }
        return campaign;
    }

    private static VerificationTemporarilyUnavailableException unavailable(String message, Throwable cause) {
        return new VerificationTemporarilyUnavailableException(message, cause);
    }

    /** status = tên enum CampaignStatus của campaign-service (Jackson mặc định, ví dụ "CANCELLED"). */
    record CampaignView(UUID id, UUID businessId, String status) {}
}
