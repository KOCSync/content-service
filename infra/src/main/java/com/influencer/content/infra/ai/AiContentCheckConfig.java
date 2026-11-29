package com.influencer.content.infra.ai;

import com.influencer.content.core.application.port.out.AiContentCheckPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Client AI kiểm tra bản nháp — cùng hệ thống AI với ingest (AiScoringClientConfig): {@code app.ai.base-url}
 * (AI_SCORING_URL) + {@code app.ai.api-key} (AI_SCORING_API_KEY, header X-Api-Key). URL trống = tắt, nút AI kiểm tra
 * trả 503. Kiểm https / độ dài key do AiScoringClientConfig làm lúc khởi động.
 */
@Configuration
public class AiContentCheckConfig {

    private static final Logger log = LoggerFactory.getLogger(AiContentCheckConfig.class);

    @Bean
    AiContentCheckPort aiContentCheckPort(RestClient.Builder builder,
                                          @Value("${app.ai.base-url:}") String baseUrl,
                                          @Value("${app.ai.api-key:}") String apiKey,
                                          @Value("${app.ai.connect-timeout:3s}") Duration connectTimeout,
                                          @Value("${app.ai.check-read-timeout:10s}") Duration readTimeout) {
        if (baseUrl == null || baseUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            log.warn("app.ai.base-url / api-key trống — TẮT AI kiểm tra bản nháp");
            return AiContentCheckPort.NOT_CONFIGURED;
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return new AiContentCheckAdapter(builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(AiScoringClientAdapter.API_KEY_HEADER, apiKey)
                .build());
    }
}
