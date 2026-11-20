package com.influencer.content.infra.ai;

import com.influencer.content.core.application.port.out.AiScoringPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Client gọi hệ thống AI chấm điểm KOC (VPS riêng, qua internet, HTTPS + header {@code X-Api-Key}).
 * <p>
 * {@code app.ai.base-url} (AI_SCORING_URL) TRỐNG = tắt: job ingest bỏ qua, service vẫn chạy bình thường.
 * Đã cấu hình thì {@code app.ai.api-key} (AI_SCORING_API_KEY) bắt buộc ≥ 32 ký tự, thiếu là dừng lúc khởi động.
 */
@Configuration
public class AiScoringClientConfig {

    private static final Logger log = LoggerFactory.getLogger(AiScoringClientConfig.class);

    @Bean
    AiScoringPort aiScoringPort(RestClient.Builder builder,
                                @Value("${app.ai.base-url:}") String baseUrl,
                                @Value("${app.ai.api-key:}") String apiKey,
                                @Value("${app.ai.connect-timeout:3s}") Duration connectTimeout,
                                @Value("${app.ai.read-timeout:30s}") Duration readTimeout) {
        if (baseUrl == null || baseUrl.isBlank()) {
            log.warn("app.ai.base-url (AI_SCORING_URL) trống — TẮT đẩy dữ liệu sang AI chấm điểm KOC");
            return AiScoringPort.NOT_CONFIGURED;
        }
        if (!baseUrl.startsWith("https://") && !baseUrl.startsWith("http://localhost")) {
            throw new IllegalStateException("AI_SCORING_URL phải là https:// (gọi qua internet)");
        }
        if (apiKey == null || apiKey.length() < 32) {
            throw new IllegalStateException("AI_SCORING_API_KEY bắt buộc (>= 32 ký tự) khi đã cấu hình AI_SCORING_URL");
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        RestClient client = builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(AiScoringClientAdapter.API_KEY_HEADER, apiKey)
                .build();
        return new AiScoringClientAdapter(client);
    }
}
