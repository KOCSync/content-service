package com.influencer.content.infra.koc;

import com.influencer.content.core.application.port.out.KocReputationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Gọi koc-service: {@code PUT /api/v1/internal/koc-profiles/{kocId}/reputation}
 * (header {@code X-Internal-Secret} = KOC_INTERNAL_SECRET — pattern
 * {@link KocVideoAdapterSupport}). Đồng bộ lỗi không chặn final-verify.
 */
@Component
public class KocReputationAdapter implements KocReputationPort {

    private static final Logger log = LoggerFactory.getLogger(KocReputationAdapter.class);

    private final RestClient restClient;

    public KocReputationAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                                @Value("${app.koc.internal-secret}") String internalSecret) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.koc.internal-secret (KOC_INTERNAL_SECRET) is required");
        }
        this.restClient = RestClient.builder()
                .baseUrl(kocBaseUrl)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .build();
    }

    @Override
    public void updateReputation(UUID kocId, BigDecimal engagementRate, boolean passed) {
        Objects.requireNonNull(kocId, "kocId");
        try {
            restClient.put()
                    .uri("/api/v1/internal/koc-profiles/{kocId}/reputation", kocId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "engagementRate", engagementRate == null ? "" : engagementRate.toPlainString(),
                            "passed", passed))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException ex) {
            // Best-effort: koc-service xuống không được phép làm hỏng final-verify.
            log.warn("Không cập nhật được reputation KOC {} (passed={}): {}",
                    kocId, passed, ex.getMessage());
        }
    }
}
