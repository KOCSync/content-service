package com.influencer.content.infra.koc;

import com.influencer.content.core.application.port.out.TikTokDirectPostPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.UUID;

@Component
public class TikTokDirectPostAdapter implements TikTokDirectPostPort {
    private final RestClient client;

    public TikTokDirectPostAdapter(@Value("${app.koc.base-url}") String baseUrl,
                                   @Value("${app.koc.internal-secret}") String secret) {
        if (secret == null || secret.isBlank()) throw new IllegalStateException("KOC internal secret is required");
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(30000);
        client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory)
                .defaultHeader("X-Internal-Secret", secret).build();
    }

    private record Body(UUID kocId, UUID accountId, Request post) { }
    private record Result(String publishId) { }

    @Override
    public String init(UUID kocId, UUID accountId, Request request) {
        try {
            Result result = client.post().uri("/api/v1/internal/tiktok-posting/init")
                    .contentType(MediaType.APPLICATION_JSON).body(new Body(kocId, accountId, request))
                    .retrieve().body(Result.class);
            if (result == null || result.publishId() == null || result.publishId().isBlank()) {
                throw new IllegalStateException("TikTok did not return a publishing ID");
            }
            return result.publishId();
        } catch (org.springframework.web.client.RestClientException e) {
            // Avoid logging upstream response bodies or signed media URLs.
            throw new IllegalStateException("Không thể xác nhận kết quả gửi tới TikTok");
        }
    }
}
