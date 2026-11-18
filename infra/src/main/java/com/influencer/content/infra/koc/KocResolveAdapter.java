package com.influencer.content.infra.koc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.KocResolvePort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.UUID;

/**
 * Đổi userId (JWT sub) → kocProfileId qua koc-service:
 * {@code GET /api/v1/internal/koc-profiles/by-user-id/{userId}} + X-Internal-Secret.
 */
@Component
public class KocResolveAdapter implements KocResolvePort {

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public KocResolveAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                             @Value("${app.koc.internal-secret}") String internalSecret) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            // Fail-fast: thieu secret cua koc thi khong goi duoc internal endpoint cua no.
            throw new IllegalStateException(
                    "app.koc.internal-secret (KOC_INTERNAL_SECRET) is required");
        }
        this.restClient = RestClient.builder()
                .baseUrl(kocBaseUrl)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .build();
    }

    @Override
    public UUID resolveKocId(UUID userId) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/koc-profiles/by-user-id/{userId}", userId)
                    .retrieve()
                    .body(String.class);
            String kocId = objectMapper.readTree(body).path("kocId").asText(null);
            if (kocId == null || kocId.isBlank()) {
                throw new OperationNotPermittedException(
                        "Tài khoản này chưa có hồ sơ KOC — không thể xác nhận nhận hàng (BR-0.1)");
            }
            return UUID.fromString(kocId);
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            if (status.value() == 404) {
                throw new OperationNotPermittedException(
                        "Tài khoản này chưa có hồ sơ KOC — không thể xác nhận nhận hàng (BR-0.1)");
            }
            throw new OperationNotPermittedException(
                    "Không tra được hồ sơ KOC từ koc-service (HTTP " + status.value() + ")");
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new OperationNotPermittedException("Không đọc được phản hồi từ koc-service");
        }
    }
}
