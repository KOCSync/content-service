package com.influencer.content.infra.campaign;

import com.influencer.content.core.application.port.out.CampaignInternalStatusPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

/**
 * campaign-service {@code GET /api/v1/internal/campaigns/{id}/status} + X-Internal-Secret (secret CỦA
 * campaign-service, {@code app.campaign.internal-secret}). Dùng cho job nền (đăng YouTube). Timeout 2s/3s.
 * Secret trống / mọi lỗi (kể cả 404) → 503 tạm thời (job giữ lại thử sau, không upload).
 */
@Component
public class CampaignInternalStatusAdapter implements CampaignInternalStatusPort {

    private static final String UNAVAILABLE = "Chưa kiểm tra được trạng thái chiến dịch";

    private final RestClient client;
    private final boolean configured;

    public CampaignInternalStatusAdapter(@Value("${app.campaign.base-url}") String baseUrl,
                                         @Value("${app.campaign.internal-secret:}") String internalSecret) {
        this.configured = internalSecret != null && !internalSecret.isBlank();
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        var builder = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory);
        if (configured) builder.defaultHeader("X-Internal-Secret", internalSecret);
        this.client = builder.build();
    }

    @Override
    public String requireStatus(UUID campaignId) {
        // Job nền: 404 (kể cả campaign không tồn tại) vẫn là lỗi tạm thời như trước.
        return findStatus(campaignId).orElseThrow(() -> new VerificationTemporarilyUnavailableException(UNAVAILABLE, null));
    }

    /**
     * 404 kèm detail "Campaign not found" (NotFoundException của campaign-service) → empty. 404 khác (sai base-url,
     * campaign-service cũ chưa có route) vẫn là 503 để không bỏ đơn vì lỗi cấu hình.
     */
    @Override
    public java.util.Optional<String> findStatus(UUID campaignId) {
        if (!configured) throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, null);
        StatusView view;
        try {
            view = client.get().uri("/api/v1/internal/campaigns/{id}/status", campaignId)
                    .retrieve().body(StatusView.class);
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound ex) {
            String body = ex.getResponseBodyAsString();
            if (body != null && body.contains("Campaign not found")) return java.util.Optional.empty();
            throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, ex);
        } catch (RestClientException ex) {
            throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, ex);
        }
        if (view == null || !campaignId.equals(view.id()) || view.status() == null || view.status().isBlank()) {
            throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, null);
        }
        return java.util.Optional.of(view.status());
    }

    record StatusView(UUID id, String status) {
    }
}
