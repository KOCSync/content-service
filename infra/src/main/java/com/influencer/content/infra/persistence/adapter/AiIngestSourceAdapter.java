package com.influencer.content.infra.persistence.adapter;

import com.influencer.content.core.application.port.out.AiIngestSourcePort;
import com.influencer.content.core.application.port.out.AiScoringPort.AiKocOrderTotals;
import com.influencer.content.core.application.port.out.AiScoringPort.AiPostRecord;
import com.influencer.content.core.domain.model.PlatformType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Đọc dữ liệu đẩy sang AI.
 * Cột checked_at / published_at là {@code timestamp} (LocalDateTime, giờ UTC) như các adapter khác.
 */
@Component
public class AiIngestSourceAdapter implements AiIngestSourcePort {

    private static final String SNAPSHOTS_SQL = """
            SELECT s.id, s.post_id, s.koc_id, p.platform, p.published_at, s.checked_at,
                   s.view_count, s.like_count, s.comment_count, s.share_count,
                   c.title, c.description, c.hashtags
            FROM post_performance_snapshots s
            JOIN published_posts p ON p.id = s.post_id
            LEFT JOIN post_captions c ON c.post_id = s.post_id
            WHERE s.snapshot_type = 'DAILY'
              AND (s.checked_at > :cursorAt OR (s.checked_at = :cursorAt AND s.id > :cursorId))
            ORDER BY s.checked_at, s.id
            """;

    private static final String ORDER_TOTALS_JPQL = """
            SELECT o.kocId, COUNT(o), COALESCE(SUM(o.amount), 0)
            FROM CampaignOrderJpaEntity o
            WHERE o.attributionStatus = 'ATTRIBUTED' AND o.kocId IS NOT NULL
            GROUP BY o.kocId
            ORDER BY o.kocId
            """;

    @PersistenceContext
    private EntityManager em;

    @Override
    @Transactional(readOnly = true)
    public List<AiPostRecord> findDailySnapshotsAfter(Instant cursorAt, UUID cursorId, int limit) {
        @SuppressWarnings("unchecked")
        List<Object[]> rows = em.createNativeQuery(SNAPSHOTS_SQL)
                .setParameter("cursorAt", LocalDateTime.ofInstant(cursorAt, ZoneOffset.UTC))
                .setParameter("cursorId", cursorId)
                .setMaxResults(limit)
                .getResultList();
        return rows.stream().map(AiIngestSourceAdapter::toPostRecord).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AiKocOrderTotals> orderTotalsByKoc() {
        List<Object[]> rows = em.createQuery(ORDER_TOTALS_JPQL, Object[].class).getResultList();
        return rows.stream()
                .map(r -> new AiKocOrderTotals((UUID) r[0], ((Number) r[1]).longValue(), toBigDecimal(r[2])))
                .toList();
    }

    private static AiPostRecord toPostRecord(Object[] r) {
        return new AiPostRecord(
                toUuid(r[0]), toUuid(r[1]), toUuid(r[2]),
                r[3] == null ? null : PlatformType.valueOf(r[3].toString()),
                toInstant(r[4]), toInstant(r[5]),
                toInteger(r[6]), toInteger(r[7]), toInteger(r[8]), toInteger(r[9]),
                (String) r[10], (String) r[11],
                PostCaptionPersistenceAdapter.splitHashtags((String) r[12]));
    }

    static UUID toUuid(Object v) {
        if (v == null) return null;
        return v instanceof UUID u ? u : UUID.fromString(v.toString());
    }

    static Integer toInteger(Object v) {
        return v == null ? null : ((Number) v).intValue();
    }

    static BigDecimal toBigDecimal(Object v) {
        if (v == null) return BigDecimal.ZERO;
        return v instanceof BigDecimal b ? b : new BigDecimal(v.toString());
    }

    /** timestamp không múi giờ = UTC (quy ước của content-service). */
    static Instant toInstant(Object v) {
        if (v == null) return null;
        if (v instanceof Instant i) return i;
        if (v instanceof Timestamp t) return t.toLocalDateTime().toInstant(ZoneOffset.UTC);
        if (v instanceof LocalDateTime l) return l.toInstant(ZoneOffset.UTC);
        if (v instanceof OffsetDateTime o) return o.toInstant();
        throw new IllegalArgumentException("Kiểu thời gian không hỗ trợ: " + v.getClass());
    }
}
