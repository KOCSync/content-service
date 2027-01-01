package com.influencer.content.infra.campaign;

import com.influencer.content.core.application.port.out.CampaignTaskKpiPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * campaign-service {@code PUT /api/v1/internal/tasks/{taskId}/kpi-result} + X-Internal-Secret
 * (secret CỦA campaign-service, env {@code CAMPAIGN_INTERNAL_SECRET}).
 * Secret trống → {@link #isConfigured()} = false, job tự bỏ qua (pod vẫn chạy).
 */
@Component
public class CampaignTaskKpiAdapter implements CampaignTaskKpiPort {

    private final RestClient client;
    private final boolean configured;

    public CampaignTaskKpiAdapter(@Value("${app.campaign.base-url}") String baseUrl,
                                  @Value("${app.campaign.internal-secret:}") String internalSecret) {
        this.configured = internalSecret != null && !internalSecret.isBlank();
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        var builder = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory);
        if (configured) builder.defaultHeader("X-Internal-Secret", internalSecret);
        this.client = builder.build();
    }

    @Override
    public boolean isConfigured() {
        return configured;
    }

    @Override
    public Outcome reportKpiResult(UUID taskId, long views, long likes, Instant measuredAt) {
        if (!configured) throw new IllegalStateException("app.campaign.internal-secret is not configured");
        try {
            client.put().uri("/api/v1/internal/tasks/{taskId}/kpi-result", taskId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new KpiResult(views, likes, measuredAt.toString()))
                    .retrieve()
                    .toBodilessEntity();
            return Outcome.RECORDED;
        } catch (RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 409) return Outcome.SCORES_FINALIZED;
            throw ex;
        }
    }

    record KpiResult(long views, long likes, String measuredAt) {
    }
}
