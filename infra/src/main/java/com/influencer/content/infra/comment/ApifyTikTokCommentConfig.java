package com.influencer.content.infra.comment;

import com.influencer.content.core.application.port.out.TikTokCommentPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * Tạo {@link TikTokCommentPort}. Khi {@code app.tiktok-comments.token} trống
 * thì dùng {@link TikTokCommentPort#NOT_CONFIGURED} để dịch vụ vẫn khởi động
 * bình thường và API trả {@code available=false}.
 */
@Configuration
public class ApifyTikTokCommentConfig {

    private static final Logger log = LoggerFactory.getLogger(ApifyTikTokCommentConfig.class);

    @Bean
    public TikTokCommentPort tikTokCommentPort(
            @Value("${app.tiktok-comments.base-url:https://api.apify.com/v2}") String baseUrl,
            @Value("${app.tiktok-comments.token:}") String token,
            @Value("${app.tiktok-comments.actor:clockworks~tiktok-comments-scraper}") String actor,
            @Value("${app.tiktok-comments.max-comments:50}") int maxComments,
            @Value("${app.tiktok-comments.connect-timeout:5s}") Duration connectTimeout,
            @Value("${app.tiktok-comments.read-timeout:120s}") Duration readTimeout) {
        if (token == null || token.isBlank()) {
            log.warn("TikTok comment provider is not configured (app.tiktok-comments.token blank) "
                    + "— comment ingestion is disabled");
            return TikTokCommentPort.NOT_CONFIGURED;
        }
        if (actor == null || actor.isBlank()) {
            throw new IllegalStateException(
                    "app.tiktok-comments.actor (APIFY_TIKTOK_ACTOR_ID) is required when a token is set");
        }
        // Apify actor ID trong URL path dung dang owner~actor-name (khong phai owner/actor-name).
        String normalizedActor = actor.trim().replace('/', '~');
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) connectTimeout.toMillis());
        factory.setReadTimeout((int) readTimeout.toMillis());
        RestClient client = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .build();
        log.info("TikTok comment provider configured (actor={}, maxComments={})", normalizedActor, maxComments);
        return new ApifyTikTokCommentAdapter(client, normalizedActor, maxComments);
    }
}
