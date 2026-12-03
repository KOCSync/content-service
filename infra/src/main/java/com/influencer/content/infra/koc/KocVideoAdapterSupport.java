package com.influencer.content.infra.koc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.PlatformVideoQueryPort;
import com.influencer.content.core.domain.exception.SocialVerificationUnavailableException;
import com.influencer.content.core.domain.model.PlatformType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * BIZ-5 (multi-platform) — gọi koc-service:
 * {@code GET /api/v1/internal/social/{platform}/videos/{kocId}/{videoId}}
 * + X-Internal-Secret (pattern {@link KocResolveAdapter}).
 *
 * <p>R9: KOC chưa link / unlink platform → koc-service trả available=false +
 * reason bắt đầu bằng {@code NO_} → throw {@link SocialVerificationUnavailableException}
 * (PostService đánh FAIL, không bỏ qua).</p>
 */
public abstract class KocVideoAdapterSupport implements PlatformVideoQueryPort {

    private final PlatformType platformType;
    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    protected KocVideoAdapterSupport(PlatformType platformType, String kocBaseUrl,
                                     String internalSecret) {
        if (internalSecret == null || internalSecret.isEmpty()) {
            throw new IllegalStateException(
                    "app.koc.internal-secret (KOC_INTERNAL_SECRET) is required");
        }
        this.platformType = platformType;
        this.restClient = RestClient.builder()
                .baseUrl(kocBaseUrl)
                .defaultHeader("X-Internal-Secret", internalSecret)
                .build();
    }

    @Override
    public final PlatformType platform() {
        return platformType;
    }

    @Override
    public VideoInfo fetchVideoInfo(UUID kocId, String videoId) {
        try {
            String body = restClient.get()
                    .uri("/api/v1/internal/social/{platform}/videos/{kocId}/{videoId}",
                            platformType.name().toLowerCase(), kocId, videoId)
                    .retrieve()
                    .body(String.class);
            JsonNode node = objectMapper.readTree(body);
            boolean available = node.path("available").asBoolean(false);
            boolean exists = node.path("exists").asBoolean(false);
            String title = node.path("title").isNull() ? null : node.path("title").asText(null);
            String description = node.path("description").isNull() ? null : node.path("description").asText(null);
            List<String> hashtags = new ArrayList<>();
            if (node.path("hashtags").isArray()) {
                for (JsonNode h : node.path("hashtags")) {
                    if (h.isTextual() && !h.asText().isBlank()) {
                        hashtags.add(h.asText());
                    }
                }
            }
            Integer viewCount = nullableInt(node, "viewCount");
            Integer likeCount = nullableInt(node, "likeCount");
            Integer commentCount = nullableInt(node, "commentCount");
            Integer shareCount = nullableInt(node, "shareCount");
            // R9: available=false với lý do NO_xxx (chưa link/unlink) hoặc
            // TOKEN_EXPIRED_NO_REFRESH (token hết hạn — lỗi tạm thời, KOC link lại)
            // → exception để PostService phân loại (xác định vs tạm thời).
            if (!available) {
                String reason = node.path("reason").asText("");
                if (reason.startsWith("NO_") || "TOKEN_EXPIRED_NO_REFRESH".equals(reason)) {
                    throw new SocialVerificationUnavailableException(reason);
                }
            }
            return new VideoInfo(available, exists, title, description, hashtags,
                    viewCount, likeCount, commentCount, shareCount);
        } catch (RestClientResponseException ex) {
            HttpStatusCode status = ex.getStatusCode();
            String reason = ex.getResponseHeaders() == null ? null : ex.getResponseHeaders().getFirst("X-Social-Error");
            if (status.value() == 422 && ("REAUTH_REQUIRED".equals(reason) || "PERMISSION_REQUIRED".equals(reason))) {
                throw new com.influencer.content.core.domain.exception.SocialAccountActionRequiredException(
                        platformType == PlatformType.YOUTUBE ? "YouTube" : platformType.name(), reason);
            }
            org.slf4j.LoggerFactory.getLogger(KocVideoAdapterSupport.class).warn(
                    "Social video query failed platform={} kocHttpStatus={} reason={}", platformType, status.value(),
                    reason != null && reason.matches("[A-Z_]{1,64}") ? reason : "UNCLASSIFIED");
            if (status.value() == 404) {
                return new VideoInfo(false, false, null, null, List.of(),
                        null, null, null, null);
            }
            if (status.value() == 422) {
                throw new SocialVerificationUnavailableException("ACCOUNT_UNLINKED");
            }
            if ("YOUTUBE_API_DISABLED".equals(reason)) {
                throw new com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException(
                        "YouTube Data API chưa được bật cho ứng dụng. Vui lòng liên hệ quản trị viên.", null);
            }
            throw new IllegalStateException(
                    "Không tra được video " + platformType + " từ koc-service (HTTP "
                            + status.value() + ")", ex);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Không đọc được phản hồi video " + platformType
                    + " từ koc-service", ex);
        }
    }

    /** Đọc field integer từ JSON — null nếu thiếu/hỏng (stats là dữ liệu tham khảo). */
    private static Integer nullableInt(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isInt() ? v.asInt() : null;
    }
}
