package com.influencer.content.infra.ai;

import com.influencer.content.core.application.port.out.PostEngagementAuditPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Client AI đánh giá tương tác ảo — dùng chung hệ thống AI với ingest / kiểm tra bản nháp:
 * {@code app.ai.base-url} (AI_SCORING_URL) + {@code app.ai.api-key} (AI_SCORING_API_KEY, header X-Api-Key).
 * URL trống = tắt: endpoint trả 503.
 */
@Configuration
public class PostEngagementAuditConfig {

    private static final Logger log = LoggerFactory.getLogger(PostEngagementAuditConfig.class);

    @Bean
    PostEngagementAuditPort postEngagementAuditPort(RestClient.Builder builder,
                                                    @Value("${app.ai.base-url:}") String baseUrl,
                                                    @Value("${app.ai.api-key:}") String apiKey,
                                                    @Value("${app.ai.audit-connect-timeout:3s}") Duration connectTimeout,
                                                    @Value("${app.ai.audit-read-timeout:20s}") Duration readTimeout) {
        if (baseUrl == null || baseUrl.isBlank() || apiKey == null || apiKey.isBlank()) {
            log.warn("app.ai.base-url / api-key trống — Tắt AI đánh giá tương tác bài đăng");
            return PostEngagementAuditPort.NOT_CONFIGURED;
        }
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return new PostEngagementAuditAdapter(builder.clone()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(AiScoringClientAdapter.API_KEY_HEADER, apiKey)
                .build());
    }
}
