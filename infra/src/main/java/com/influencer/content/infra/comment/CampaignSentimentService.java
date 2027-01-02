package com.influencer.content.infra.comment;

import com.influencer.content.core.application.port.in.CampaignSentimentUseCase;
import com.influencer.content.core.application.port.out.CampaignOwnerPort;
import com.influencer.content.core.domain.exception.OperationNotPermittedException;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class CampaignSentimentService implements CampaignSentimentUseCase {
    private static final System.Logger LOG = System.getLogger(CampaignSentimentService.class.getName());
    private final CampaignOwnerPort owners;
    /** Campaign đã dừng (CANCELLED): không chạy phân tích mới (tốn lượt model); xem kết quả cũ vẫn được. */
    private final com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard;
    private final JdbcTemplate jdbc;
    private final RestClient model;
    private final String version;
    private final boolean enabled;
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(4));

    public CampaignSentimentService(CampaignOwnerPort owners, JdbcTemplate jdbc,
            @Value("${SENTIMENT_MODEL_URL:}") String url, @Value("${SENTIMENT_MODEL_VERSION:}") String version,
            com.influencer.content.core.application.service.CampaignOpenGuard campaignGuard) {
        this.campaignGuard = Objects.requireNonNull(campaignGuard, "campaignGuard");
        this.owners = owners;
        this.jdbc = jdbc;
        this.version = version;
        this.enabled = !url.isBlank() && !version.isBlank();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.model = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    @Override
    public Summary get(UUID businessId, UUID campaignId, boolean start) {
        if (businessId == null || !businessId.equals(owners.requireBusinessId(campaignId))) {
            throw new OperationNotPermittedException("Only the campaign owner may analyze comments");
        }
        if (start) campaignGuard.assertNotStopped(campaignId);
        var texts = jdbc.query("""
                SELECT content FROM (
                    SELECT c.content, c.post_id, c.comment_id
                    FROM post_comments c JOIN published_posts p ON p.id = c.post_id
                    WHERE p.campaign_id = ? AND lower(p.status::text) = 'verified'
                    ORDER BY c.fetched_at DESC NULLS LAST, c.post_id, c.comment_id
                    LIMIT 500
                ) sample ORDER BY post_id, comment_id
                """, (row, n) -> Objects.toString(row.getString(1), ""), campaignId);
        if (texts.isEmpty()) return empty("NO_COMMENTS", 0);
        if (!enabled) return empty("UNAVAILABLE", texts.size());
        String fingerprint = fingerprint(texts);
        var existing = load(campaignId, fingerprint);
        if (!start || "READY".equals(existing.status())) return existing;

        UUID attempt = UUID.randomUUID();
        int claimed = jdbc.update("""
                INSERT INTO campaign_comment_sentiment
                    (campaign_id, fingerprint, model_version, attempt, status, sample_size, updated_at)
                VALUES (?, ?, ?, ?, 'RUNNING', ?, now())
                ON CONFLICT (campaign_id, fingerprint, model_version) DO UPDATE
                SET attempt = excluded.attempt, status = 'RUNNING', updated_at = now()
                WHERE campaign_comment_sentiment.status = 'UNAVAILABLE'
                   OR (campaign_comment_sentiment.status = 'RUNNING'
                       AND campaign_comment_sentiment.updated_at < now() - interval '1 hour')
                """, campaignId, fingerprint, version, attempt, texts.size());
        if (claimed == 1) {
            try {
                executor.execute(() -> classify(campaignId, fingerprint, attempt, texts));
            } catch (RejectedExecutionException e) {
                complete(campaignId, fingerprint, attempt, "UNAVAILABLE", new int[4]);
            }
        }
        return load(campaignId, fingerprint);
    }

    private Summary load(UUID campaignId, String fingerprint) {
        return jdbc.query("""
                SELECT status, sample_size, positive, neutral, negative, unclassified, updated_at
                FROM campaign_comment_sentiment WHERE campaign_id = ? AND fingerprint = ? AND model_version = ?
                """, (row, n) -> {
            Instant updated = row.getTimestamp(7).toInstant();
            String status = row.getString(1);
            if ("RUNNING".equals(status) && updated.plusSeconds(3600).isBefore(Instant.now())) {
                status = "UNAVAILABLE";
            }
            return new Summary(status, row.getInt(2), row.getInt(3), row.getInt(4),
                    row.getInt(5), row.getInt(6), version, updated);
        }, campaignId, fingerprint, version).stream().findFirst().orElseGet(() -> empty("NOT_STARTED", 0));
    }

    private Summary empty(String status, int count) {
        return new Summary(status, count, 0, 0, 0, 0, version, null);
    }

    private void classify(UUID campaign, String fingerprint, UUID attempt, List<String> texts) {
        int[] counts = new int[4];
        try {
            List<String> words = texts.stream().filter(t -> t.codePoints().anyMatch(Character::isLetter)).toList();
            counts[3] = texts.size() - words.size();
            for (int i = 0; i < words.size(); i += 32) {
                var batch = words.subList(i, Math.min(i + 32, words.size()));
                var response = model.post().uri("/classify").body(new Request(batch)).retrieve().body(Result.class);
                if (response == null || !version.equals(response.version()) || response.labels() == null
                        || response.labels().size() != batch.size()) {
                    throw new IllegalStateException("Invalid sentiment inference response");
                }
                for (String label : response.labels()) {
                    counts[switch (label) {
                        case "POS" -> 0;
                        case "NEU" -> 1;
                        case "NEG" -> 2;
                        case "UNKNOWN" -> 3;
                        default -> throw new IllegalStateException("Unexpected sentiment label");
                    }]++;
                }
            }
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Sentiment inference failed for campaign {0}: {1}",
                    campaign, e.getClass().getSimpleName());
            complete(campaign, fingerprint, attempt, "UNAVAILABLE", new int[4]);
            return;
        }
        complete(campaign, fingerprint, attempt, "READY", counts);
    }

    private void complete(UUID campaign, String fingerprint, UUID attempt, String status, int[] counts) {
        jdbc.update("""
                UPDATE campaign_comment_sentiment
                SET status = ?, positive = ?, neutral = ?, negative = ?, unclassified = ?, updated_at = now()
                WHERE campaign_id = ? AND fingerprint = ? AND model_version = ? AND attempt = ?
                """, status, counts[0], counts[1], counts[2], counts[3], campaign, fingerprint, version, attempt);
    }

    private static String fingerprint(List<String> texts) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            for (String text : texts) {
                byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
                digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.length).array());
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
    }

    public record Request(List<String> texts) {}
    public record Result(String version, List<String> labels) {}
}
