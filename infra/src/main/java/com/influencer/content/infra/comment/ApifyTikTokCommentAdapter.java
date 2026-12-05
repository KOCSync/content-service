package com.influencer.content.infra.comment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.influencer.content.core.application.port.out.TikTokCommentPort;
import com.influencer.content.core.domain.exception.VerificationTemporarilyUnavailableException;
import com.influencer.content.infra.persistence.entity.PostCommentJpaEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Adapter lấy bình luận TikTok qua provider bên thứ ba (mặc định Apify actor
 * {@code clockworks/tiktok-comments-scraper}) bằng endpoint đồng bộ
 * {@code POST /acts/{actor}/run-sync-get-dataset-items}.
 *
 * <p>Lý do dùng provider: TikTok Display API không có endpoint đọc bình luận
 * (chỉ trả {@code comment_count}). Provider là dịch vụ ngoài, không chính thức,
 * nên mọi lỗi đều được coi là tạm thời và không chặn UI.</p>
 *
 * <p>Trường JSON của provider có thể đổi tên theo thời gian nên phần đọc dùng
 * nhiều alias; bình luận thiếu id hoặc nội dung bị bỏ qua để không sinh dòng rác.</p>
 */
public class ApifyTikTokCommentAdapter implements TikTokCommentPort {

    private static final Logger log = LoggerFactory.getLogger(ApifyTikTokCommentAdapter.class);

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String actor;
    private final int defaultMaxComments;

    public ApifyTikTokCommentAdapter(RestClient restClient, String actor, int defaultMaxComments) {
        this.restClient = restClient;
        this.actor = actor;
        this.defaultMaxComments = Math.max(1, Math.min(defaultMaxComments, MAX_PAGE));
    }

    @Override
    public boolean isConfigured() {
        return true;
    }

    @Override
    public CommentPage listComments(String postUrl, int maxCount) {
        int limit = maxCount <= 0 ? defaultMaxComments : Math.min(maxCount, MAX_PAGE);
        Map<String, Object> body = actor.equalsIgnoreCase("apidojo~tiktok-comments-scraper")
                ? Map.of("postURLs", List.of(postUrl), "maxCommentsPerPost", limit,
                        "maxItems", limit, "includeReplies", false)
                : Map.of("postURLs", List.of(postUrl), "commentsPerPost", limit);
        try {
            String raw = restClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/acts/{actor}/run-sync-get-dataset-items")
                            .build(actor))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parse(raw, limit);
        } catch (RestClientResponseException ex) {
            // Không log token/body provider; chỉ log status để chẩn đoán.
            log.warn("TikTok comment provider returned HTTP {} for post {}", ex.getStatusCode().value(),
                    mask(postUrl));
            throw new VerificationTemporarilyUnavailableException(
                    "TikTok comment provider returned HTTP " + ex.getStatusCode().value(), ex);
        } catch (RestClientException ex) {
            log.warn("TikTok comment provider call failed for post {}: {}", mask(postUrl),
                    ex.getClass().getSimpleName());
            throw new VerificationTemporarilyUnavailableException(
                    "TikTok comment provider is unavailable", ex);
        }
    }

    private CommentPage parse(String raw, int limit) {
        if (raw == null || raw.isBlank()) {
            return new CommentPage(List.of(), false);
        }
        final JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new VerificationTemporarilyUnavailableException(
                    "TikTok comment provider returned malformed JSON", ex);
        }
        if (!root.isArray()) {
            throw new VerificationTemporarilyUnavailableException(
                    "TikTok comment provider returned an unexpected payload", null);
        }
        List<VideoComment> comments = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JsonNode item : root) {
            VideoComment comment = toComment(item);
            if (comment != null && seen.add(comment.commentId())) {
                comments.add(comment);
            }
            if (comments.size() >= limit) {
                break;
            }
        }
        return new CommentPage(List.copyOf(comments), root.size() > comments.size());
    }

    private VideoComment toComment(JsonNode item) {
        if (item == null || !item.isObject()) {
            return null;
        }
        String id = firstText(item, "cid", "commentId", "id", "digest");
        String text = firstText(item, "text", "comment");
        if (id == null || text == null) {
            return null;
        }
        String author = nestedText(item, "user", "uniqueId");
        if (author == null) {
            author = nestedText(item, "user", "username");
        }
        if (author == null) {
            author = firstText(item, "uniqueId", "authorName", "nickname");
        }
        String avatar = null;
        if (!actor.equalsIgnoreCase("apidojo~tiktok-comments-scraper")) {
            avatar = nestedText(item, "user", "avatarThumbnail");
            if (avatar == null) {
                avatar = firstText(item, "avatarThumbnail", "avatar");
            }
        }
        return new VideoComment(
                cut(id, PostCommentJpaEntity.COMMENT_ID_MAX),
                cut(text, PostCommentJpaEntity.CONTENT_MAX),
                Math.max(0, firstInt(item, "likesCount", "likeCount", "digestLikeCount")),
                Math.max(0, firstInt(item, "replyCommentTotal", "repliesCount", "replyCount")),
                cut(author, PostCommentJpaEntity.AUTHOR_NAME_MAX),
                cut(avatar, PostCommentJpaEntity.AUTHOR_AVATAR_MAX),
                firstInstant(item));
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode v = node.path(field);
            if (v.isTextual() && !v.asText().isBlank()) {
                return v.asText();
            }
            if (v.isIntegralNumber()) {
                return v.asText();
            }
        }
        return null;
    }

    private static String nestedText(JsonNode node, String parent, String field) {
        JsonNode nested = node.path(parent);
        return nested.isObject() ? firstText(nested, field) : null;
    }

    private static int firstInt(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode v = node.path(field);
            if (v.isIntegralNumber()) {
                return v.asInt();
            }
            if (v.isTextual()) {
                try {
                    return Integer.parseInt(v.asText().strip());
                } catch (NumberFormatException ignored) {
                    // thử field kế tiếp
                }
            }
        }
        return 0;
    }

    private static Instant firstInstant(JsonNode node) {
        JsonNode epoch = node.path("createTime");
        if (epoch.isIntegralNumber()) {
            return Instant.ofEpochSecond(epoch.asLong());
        }
        String iso = firstText(node, "createdAt", "createTimeISO");
        if (iso != null) {
            try {
                return Instant.parse(iso);
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String cut(String value, int max) {
        if (value == null) {
            return null;
        }
        String v = value.strip();
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() <= max) {
            return v;
        }
        int end = Character.isHighSurrogate(v.charAt(max - 1)) ? max - 1 : max;
        return v.substring(0, end);
    }

    /** Ẩn phần handle khi ghi log (tránh log URL đầy đủ của người dùng). */
    private static String mask(String postUrl) {
        int idx = postUrl == null ? -1 : postUrl.indexOf("/video/");
        return idx < 0 ? "tiktok-post" : "tiktok-post/" + postUrl.substring(idx + "/video/".length());
    }
}
