package com.influencer.content.infra.koc;

import com.influencer.content.core.application.port.out.TikTokDirectPostPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.UUID;

@Component
public class TikTokDirectPostAdapter implements TikTokDirectPostPort {
    private static final Logger log = LoggerFactory.getLogger(TikTokDirectPostAdapter.class);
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
    private record Result(String publishId, String rejection) { }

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
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 422 && e.getResponseHeaders() != null
                    && "not-submitted".equals(e.getResponseHeaders().getFirst("X-TikTok-Post-Outcome"))) {
                Result rejection = e.getResponseBodyAs(Result.class);
                if (rejection != null && rejection.publishId() == null
                        && rejection.rejection() != null && !rejection.rejection().isBlank()) {
                    throw new NotSubmitted(rejection.rejection());
                }
            }
            log.warn("TikTok posting initialization via koc-service returned HTTP {}", e.getStatusCode().value());
            throw new IllegalStateException("Không thể xác nhận kết quả gửi tới TikTok");
        } catch (org.springframework.web.client.RestClientException e) {
            // Avoid logging upstream response bodies or signed media URLs.
            log.warn("TikTok posting initialization via koc-service failed without an HTTP response");
            throw new IllegalStateException("Không thể xác nhận kết quả gửi tới TikTok");
        }
    }
}
