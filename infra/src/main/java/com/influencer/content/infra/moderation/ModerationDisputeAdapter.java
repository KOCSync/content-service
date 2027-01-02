package com.influencer.content.infra.moderation;

import com.influencer.content.core.application.port.out.DisputeStatusPort;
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
 * moderation-service {@code GET /api/v1/internal/disputes/active?campaignId=} + X-Internal-Secret
 * (secret CỦA moderation-service, {@code app.moderation.internal-secret}). Dùng cho job lưu trữ video.
 * URL hoặc secret trống / lỗi / phản hồi sai → 503 tạm thời: job giữ file, lượt sau kiểm lại.
 */
@Component
public class ModerationDisputeAdapter implements DisputeStatusPort {

    private static final String UNAVAILABLE = "Chưa kiểm tra được khiếu nại của chiến dịch";

    private final RestClient client;
    private final boolean configured;

    public ModerationDisputeAdapter(@Value("${app.moderation.base-url:}") String baseUrl,
                                    @Value("${app.moderation.internal-secret:}") String internalSecret) {
        this.configured = baseUrl != null && !baseUrl.isBlank() && internalSecret != null && !internalSecret.isBlank();
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        var builder = RestClient.builder().requestFactory(requestFactory);
        if (configured) {
            builder.baseUrl(baseUrl).defaultHeader("X-Internal-Secret", internalSecret);
        }
        this.client = builder.build();
    }

    @Override
    public boolean hasActiveDispute(UUID campaignId) {
        if (!configured) throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, null);
        ActiveView view;
        try {
            view = client.get().uri("/api/v1/internal/disputes/active?campaignId={id}", campaignId)
                    .retrieve().body(ActiveView.class);
        } catch (RestClientException ex) {
            throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, ex);
        }
        if (view == null || !campaignId.equals(view.campaignId()) || view.active() == null) {
            throw new VerificationTemporarilyUnavailableException(UNAVAILABLE, null);
        }
        return view.active();
    }

    record ActiveView(UUID campaignId, Boolean active) {
    }
}
