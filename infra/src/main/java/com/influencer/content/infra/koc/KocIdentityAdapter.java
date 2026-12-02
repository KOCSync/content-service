package com.influencer.content.infra.koc;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.KocIdentityPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * Tra code + họ tên KOC qua koc-service internal endpoint
 * {@code GET /api/v1/internal/koc-profiles/{id}/summary} với X-Internal-Secret.
 * Kết quả cache tạm trong bộ nhớ (5 phút) để bảng nhiều bài cùng KOC không gọi lặp.
 * Lỗi → trả null, không chặn hiển thị.
 */
@Component
public class KocIdentityAdapter implements KocIdentityPort {

    private static final Logger log = LoggerFactory.getLogger(KocIdentityAdapter.class);
    private static final long CACHE_TTL_MILLIS = 5 * 60 * 1000L;

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final Map<UUID, CachedIdentity> cache = new ConcurrentHashMap<>();

    public KocIdentityAdapter(@Value("${app.koc.base-url}") String kocBaseUrl,
                              @Value("${app.koc.internal-secret:}") String internalSecret) {
        RestClient.Builder builder = RestClient.builder().baseUrl(kocBaseUrl);
        if (internalSecret != null && !internalSecret.isEmpty()) {
            builder = builder.defaultHeader("X-Internal-Secret", internalSecret);
        }
        this.restClient = builder.build();
    }

    @Override
    public KocIdentity resolve(UUID kocId) {
        if (kocId == null) {
            return null;
        }
        CachedIdentity cached = cache.get(kocId);
        if (cached != null && cached.expiresAt > System.currentTimeMillis()) {
            return cached.identity;
        }
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/koc-profiles/{id}/summary", kocId)
                    .retrieve()
                    .body(String.class);
            var node = objectMapper.readTree(body);
            String code = node.path("code").asText("");
            String fullName = node.path("fullName").asText("");
            KocIdentity identity = new KocIdentity(
                    code.isBlank() ? null : code, fullName.isBlank() ? null : fullName);
            cache.put(kocId, new CachedIdentity(identity,
                    System.currentTimeMillis() + CACHE_TTL_MILLIS));
            return identity;
        } catch (Exception ex) {
            log.warn("Cannot resolve KOC identity for {}: {}", kocId, ex.getClass().getSimpleName());
            return null;
        }
    }

    private record CachedIdentity(KocIdentity identity, long expiresAt) {
    }
}
